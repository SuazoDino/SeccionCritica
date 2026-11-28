package pe.uni.seccioncritica.service;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.joining;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.EventoAgenda;
import pe.uni.seccioncritica.model.Inscripcion;
import pe.uni.seccioncritica.model.Movimiento;

/** Constancia de matrícula en PDF con los cursos, secciones, horarios y créditos vigentes. */
@Service
public class ConstanciaService {
    private static final Color VERDE = new Color(0x16, 0x5c, 0x4e);
    private static final Color TINTA = new Color(0x14, 0x2e, 0x2c);
    private static final Color GRIS = new Color(0x5b, 0x6d, 0x64);
    private static final Color FONDO = new Color(0xe9, 0xee, 0xe4);
    private static final DateTimeFormatter EMISION = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final MatriculaService matricula;
    private final CalendarioAcademico calendario;

    public ConstanciaService(MatriculaService matricula, CalendarioAcademico calendario) {
        this.matricula = matricula;
        this.calendario = calendario;
    }

    /** Lectura consistente: cursos, horarios y créditos salen de la misma foto de la base. */
    @Transactional(readOnly = true)
    public byte[] generar(long estudianteId) {
        var estudiante = matricula.estudiante(estudianteId);
        var inscripciones = matricula.inscripciones(estudianteId);
        if (inscripciones.isEmpty())
            throw new DatosInvalidosException("Aún no tienes matrículas: la constancia se emite cuando confirmas al menos un curso.");
        var horarios = matricula.agenda(estudianteId).stream().collect(groupingBy(EventoAgenda::codigo));
        int creditos = matricula.creditos(estudianteId);

        var salida = new ByteArrayOutputStream();
        var documento = new Document(PageSize.A4, 54, 54, 60, 54);
        PdfWriter.getInstance(documento, salida);
        documento.addTitle("Constancia de matrícula " + calendario.periodo() + " · " + estudiante.codigo());
        documento.addAuthor("Sección Crítica");
        documento.open();
        encabezado(documento);
        documento.add(datosDelEstudiante(estudiante, creditos));
        documento.add(tablaDeCursos(inscripciones, horarios, creditos));
        documento.add(espaciado(new Paragraph(
                "Esta constancia refleja las matrículas vigentes al momento de su emisión. Un retiro posterior la deja "
                        + "sin efecto para ese curso; emite una nueva desde el portal cuando la necesites.",
                fuente(8, Font.NORMAL, GRIS)), 28, 0));
        documento.close();
        return salida.toByteArray();
    }

    private void encabezado(Document documento) {
        documento.add(new Paragraph("SECCIÓN CRÍTICA", fuente(10, Font.BOLD, VERDE)));
        documento.add(espaciado(new Paragraph("Constancia de matrícula", fuente(22, Font.BOLD, TINTA)), 4, 2));
        documento.add(new Paragraph("Período académico " + calendario.periodo(), fuente(11, Font.NORMAL, GRIS)));
    }

    private static PdfPTable datosDelEstudiante(Estudiante estudiante, int creditos) {
        var datos = new PdfPTable(new float[]{1.3f, 3f});
        datos.setWidthPercentage(100);
        datos.setSpacingBefore(20);
        fila(datos, "Estudiante", estudiante.nombre());
        fila(datos, "Código", estudiante.codigo());
        fila(datos, "Créditos matriculados", creditos + " de " + estudiante.maxCreditos() + " permitidos");
        fila(datos, "Fecha de emisión", ZonedDateTime.now(Movimiento.ZONA).format(EMISION) + " (hora de Lima)");
        return datos;
    }

    private static PdfPTable tablaDeCursos(List<Inscripcion> inscripciones, Map<String, List<EventoAgenda>> horarios,
                                           int creditos) {
        var tabla = new PdfPTable(new float[]{1.1f, 2.6f, 0.9f, 3.2f, 0.9f});
        tabla.setWidthPercentage(100);
        tabla.setSpacingBefore(24);
        tabla.setHeaderRows(1);
        for (var titulo : List.of("Código", "Curso", "Sección", "Horario", "Créditos")) {
            var celda = celda(titulo, fuente(9, Font.BOLD, Color.WHITE));
            celda.setBackgroundColor(VERDE);
            tabla.addCell(celda);
        }
        for (var i : inscripciones) filaDeCurso(tabla, i, horarios.getOrDefault(i.codigo(), List.of()));
        var total = celda("Total de créditos", fuente(9, Font.BOLD, TINTA));
        total.setColspan(4);
        total.setBackgroundColor(FONDO);
        tabla.addCell(total);
        var suma = centrada(String.valueOf(creditos), fuente(9, Font.BOLD, TINTA));
        suma.setBackgroundColor(FONDO);
        tabla.addCell(suma);
        return tabla;
    }

    private static void filaDeCurso(PdfPTable tabla, Inscripcion inscripcion, List<EventoAgenda> sesiones) {
        tabla.addCell(celda(inscripcion.codigo(), fuente(9, Font.BOLD, TINTA)));
        tabla.addCell(celda(inscripcion.curso(), fuente(9, Font.NORMAL, TINTA)));
        tabla.addCell(celda(inscripcion.seccion(), fuente(9, Font.NORMAL, TINTA)));
        tabla.addCell(celda(sesiones.stream().map(h -> h.tipo().etiqueta() + ": " + h.horario()).collect(joining("\n")),
                fuente(8, Font.NORMAL, TINTA)));
        tabla.addCell(centrada(String.valueOf(inscripcion.creditos()), fuente(9, Font.NORMAL, TINTA)));
    }

    private static PdfPCell centrada(String texto, Font fuente) {
        var celda = celda(texto, fuente);
        celda.setHorizontalAlignment(Element.ALIGN_CENTER);
        return celda;
    }

    private static Font fuente(float tamano, int estilo, Color color) {
        return new Font(Font.HELVETICA, tamano, estilo, color);
    }

    private static Paragraph espaciado(Paragraph parrafo, float antes, float despues) {
        parrafo.setSpacingBefore(antes);
        parrafo.setSpacingAfter(despues);
        return parrafo;
    }

    private static PdfPCell celda(String texto, Font fuente) {
        var celda = new PdfPCell(new Phrase(texto, fuente));
        celda.setPadding(6);
        celda.setBorderColor(new Color(0xdc, 0xe2, 0xd8));
        return celda;
    }

    private static void fila(PdfPTable tabla, String etiqueta, String valor) {
        var e = celda(etiqueta, fuente(9, Font.NORMAL, GRIS));
        var v = celda(valor, fuente(10, Font.BOLD, TINTA));
        e.setBorder(Rectangle.BOTTOM);
        v.setBorder(Rectangle.BOTTOM);
        tabla.addCell(e);
        tabla.addCell(v);
    }
}
