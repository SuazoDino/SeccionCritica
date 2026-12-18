package pe.uni.seccioncritica.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.AlumnoResumen;
import pe.uni.seccioncritica.model.FilaListado;
import pe.uni.seccioncritica.repository.MatriculaRepository;
import pe.uni.seccioncritica.repository.SeccionRepository;

/**
 * Listas de matriculados y de espera en CSV para abrir en Excel: UTF-8 con BOM (para que respete las tildes),
 * punto y coma como separador (el de Excel en español) y fin de línea CRLF.
 */
@Service
public class ReporteService {
    private static final String BOM = "﻿";
    private static final String ENCABEZADO = "Código de curso;Curso;Sección;Lista;Puesto;Código;Alumno;Correo";

    private final MatriculaRepository matriculas;
    private final SeccionRepository secciones;

    public ReporteService(MatriculaRepository matriculas, SeccionRepository secciones) {
        this.matriculas = matriculas;
        this.secciones = secciones;
    }

    /** Una sola lectura consistente: matriculados y espera de la misma instantánea. */
    @Transactional(readOnly = true)
    public byte[] seccion(long seccionId) {
        if (secciones.buscar(seccionId).isEmpty()) throw new RecursoNoEncontradoException("la sección", seccionId);
        return csv(matriculas.listadoMatriculados(seccionId), matriculas.listadoEspera(seccionId));
    }

    @Transactional(readOnly = true)
    public byte[] todas() {
        return csv(matriculas.listadoMatriculados(null), matriculas.listadoEspera(null));
    }

    /** Padrón de alumnos: quién activó su cuenta y cuántos créditos lleva. */
    public byte[] alumnos(List<AlumnoResumen> alumnos) {
        var texto = new StringBuilder(BOM)
                .append("Código;Apellidos y nombres;Correo;Cuenta;Estado;Créditos matriculados;Máximo de créditos\r\n");
        for (var a : alumnos) {
            texto.append(String.join(";", celda(a.codigo()), celda(a.nombre()), celda(a.correo()),
                    a.activa() ? "Activada" : "Sin activar", a.habilitado() ? "Habilitado" : "Desactivado",
                    String.valueOf(a.creditos()), String.valueOf(a.maxCreditos()))).append("\r\n");
        }
        return texto.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] csv(List<FilaListado> matriculados, List<FilaListado> espera) {
        var texto = new StringBuilder(BOM).append(ENCABEZADO).append("\r\n");
        matriculados.forEach(f -> fila(texto, f, "Matriculado", ""));
        // El puesto se cuenta por sección: la consulta ya viene ordenada por curso, sección y llegada.
        String anterior = null;
        int puesto = 0;
        for (var f : espera) {
            var clave = f.codigoCurso() + "|" + f.seccion();
            puesto = clave.equals(anterior) ? puesto + 1 : 1;
            anterior = clave;
            fila(texto, f, "En espera", String.valueOf(puesto));
        }
        return texto.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void fila(StringBuilder texto, FilaListado f, String lista, String puesto) {
        texto.append(String.join(";", celda(f.codigoCurso()), celda(f.curso()), celda(f.seccion()), lista, puesto,
                celda(f.codigo()), celda(f.nombre()), celda(f.correo()))).append("\r\n");
    }

    /**
     * Escapa una celda. Un texto que empieza con = + - @ se precede de un apóstrofo: así Excel no lo ejecuta como
     * fórmula (inyección CSV con un nombre malicioso).
     */
    static String celda(String valor) {
        if (valor == null) return "";
        var texto = valor;
        if (!texto.isEmpty() && "=+-@\t\r".indexOf(texto.charAt(0)) >= 0) texto = "'" + texto;
        if (texto.contains(";") || texto.contains("\"") || texto.contains("\n") || texto.contains("\r"))
            texto = "\"" + texto.replace("\"", "\"\"") + "\"";
        return texto;
    }
}
