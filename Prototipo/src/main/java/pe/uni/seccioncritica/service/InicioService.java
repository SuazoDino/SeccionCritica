package pe.uni.seccioncritica.service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.model.Aviso;
import pe.uni.seccioncritica.model.ConfiguracionCalendario;
import pe.uni.seccioncritica.model.BloqueHorario;
import pe.uni.seccioncritica.model.EventoAgenda;
import pe.uni.seccioncritica.model.Inicio;
import pe.uni.seccioncritica.model.Movimiento;
import pe.uni.seccioncritica.model.Movimiento.Accion;
import pe.uni.seccioncritica.repository.EsperaRepository;

/** Arma la página de inicio del estudiante: su día, sus cursos, sus avisos y el calendario. */
@Service
public class InicioService {
    private static final Locale ES = Locale.forLanguageTag("es-PE");
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES);
    private static final DateTimeFormatter FECHA_CORTA = DateTimeFormatter.ofPattern("d 'de' MMMM", ES);
    private static final int MINUTOS_SEMANA = 7 * 24 * 60;
    /** Movimientos de la lista de espera que se avisan si ocurrieron en estos días. */
    private static final Duration AVISO_RECIENTE = Duration.ofDays(7);

    private final MatriculaService matricula;
    private final EsperaRepository esperas;
    private final CalendarioAcademico calendario;

    public InicioService(MatriculaService matricula, EsperaRepository esperas, CalendarioAcademico calendario) {
        this.matricula = matricula;
        this.esperas = esperas;
        this.calendario = calendario;
    }

    /** @param ahora fecha y hora en Lima; se recibe como parámetro para poder probar cualquier momento. */
    @Transactional(readOnly = true)
    public Inicio inicio(long estudianteId, ZonedDateTime ahora) {
        var estudiante = matricula.estudiante(estudianteId);
        int creditos = matricula.creditos(estudianteId);
        var agenda = matricula.agenda(estudianteId);
        var historial = matricula.historial(estudianteId);
        int hoy = ahora.getDayOfWeek().getValue();
        int minuto = ahora.getHour() * 60 + ahora.getMinute();
        var fecha = ahora.toLocalDate();

        var clasesHoy = agenda.stream().filter(c -> c.dia() == hoy)
                .sorted(Comparator.comparingInt(EventoAgenda::inicio)).toList();
        var proxima = agenda.stream()
                .min(Comparator.comparingInt(c -> minutosHasta(c, hoy, minuto))).orElse(null);
        String cuando = proxima == null ? null : cuando(proxima, hoy, minuto);

        return new Inicio(estudiante, creditos, capitalizar(ahora.format(FECHA)), minuto,
                matricula.inscripciones(estudianteId), clasesHoy, proxima, cuando,
                calendario.estadoMatricula(ahora.toLocalDateTime()), calendario.matriculaAbierta(ahora.toLocalDateTime()),
                avisos(estudianteId, estudiante.maxCreditos() - creditos, creditos, ahora, historial),
                calendario.fechas(fecha), historial.stream().limit(4).toList());
    }

    /** Minutos que faltan para que empiece la clase, contando desde ahora y dando la vuelta a la semana. */
    private static int minutosHasta(BloqueHorario clase, int hoy, int minuto) {
        int delta = ((clase.dia() - hoy + 7) % 7) * 24 * 60 + clase.inicio() - minuto;
        return delta < 0 ? delta + MINUTOS_SEMANA : delta;
    }

    /** Días de calendario hasta la clase: 0 hoy, 1 mañana; si hoy ya empezó, es la de la próxima semana. */
    private static String cuando(BloqueHorario clase, int hoy, int minuto) {
        int dias = (clase.dia() - hoy + 7) % 7;
        if (dias == 0 && clase.inicio() <= minuto) dias = 7;
        if (dias == 0) return "Hoy";
        if (dias == 1) return "Mañana";
        return BloqueHorario.DIAS.get(clase.dia());
    }

    /** Avisos en orden de importancia: falta matricularse, novedades de la fila, esperas y créditos libres. */
    private List<Aviso> avisos(long estudianteId, int libres, int creditos, ZonedDateTime ahora,
                               List<Movimiento> historial) {
        var avisos = new ArrayList<Aviso>();
        var hoy = ahora.toLocalDateTime();
        calendario.proximaApertura(hoy).ifPresent(apertura -> avisos.add(new Aviso("info",
                "La matrícula abre el " + apertura.format(CalendarioAcademico.MOMENTO),
                "Desde esa hora podrás matricularte en la oferta del período " + calendario.periodo()
                        + ". Mientras tanto puedes revisar los cursos y sus horarios.",
                "/oferta", "Ver oferta")));
        if (calendario.matriculaAbierta(hoy) && creditos == 0)
            avisos.add(new Aviso("alerta", "Aún no te has matriculado", "La matrícula del período " + calendario.periodo()
                    + cierreMatricula(hoy).map(c -> " cierra el " + c + ".").orElse(" está abierta."),
                    "/oferta", "Ir a matrícula"));
        avisos.addAll(avisosDeLaFila(historial, ahora));
        avisos.addAll(avisosDeEspera(estudianteId));
        if (calendario.matriculaAbierta(hoy) && creditos > 0 && libres > 0)
            avisos.add(new Aviso("info", "Te quedan " + libres + " créditos",
                    cierreMatricula(hoy).map(c -> "Puedes sumar más cursos hasta el cierre de matrícula, el " + c + ".")
                            .orElse("Puedes sumar más cursos mientras la matrícula siga abierta."),
                    "/oferta", "Ver cursos disponibles"));
        return avisos;
    }

    /** Vacantes obtenidas o salidas de la fila en los últimos días (el historial viene del más reciente). */
    private static List<Aviso> avisosDeLaFila(List<Movimiento> historial, ZonedDateTime ahora) {
        var desde = ahora.toOffsetDateTime().minus(AVISO_RECIENTE);
        return historial.stream().takeWhile(m -> !m.fecha().isBefore(desde))
                .map(InicioService::avisoDeLaFila).filter(Objects::nonNull).toList();
    }

    private static Aviso avisoDeLaFila(Movimiento m) {
        return switch (m.accion()) {
            case Accion.ASIGNADA -> new Aviso("exito", "Obtuviste vacante en " + m.curso(),
                    "Se liberó un cupo en la sección " + m.seccion() + " y se te matriculó desde la lista de espera.",
                    "/matriculas", "Ver mi horario");
            case Accion.DESCARTADA -> new Aviso("alerta", "Saliste de la lista de espera de " + m.curso(), m.detalle(),
                    "/oferta", "Buscar otra sección");
            default -> null;
        };
    }

    private List<Aviso> avisosDeEspera(long estudianteId) {
        return esperas.deEstudiante(estudianteId).stream()
                .map(e -> new Aviso("info", "En lista de espera: " + e.curso(),
                        "Estás en el puesto " + e.posicion() + " de la sección " + e.seccion()
                                + ". Si se libera una vacante y cumples las reglas, se te matricula sola.",
                        "/oferta", "Ver oferta"))
                .toList();
    }

    /** "11 de diciembre (en 14 días)", o vacío si no hay un cierre por delante. Con hora si no es a las 23:59. */
    private Optional<String> cierreMatricula(java.time.LocalDateTime ahora) {
        return calendario.cierre(ahora).map(fin -> {
            long dias = ChronoUnit.DAYS.between(ahora.toLocalDate(), fin.toLocalDate());
            var hora = fin.toLocalTime().equals(ConfiguracionCalendario.CIERRE_POR_DEFECTO) ? "" : " a las " + fin.toLocalTime();
            return fin.format(FECHA_CORTA) + hora
                    + (dias == 0 ? " (hoy)" : dias == 1 ? " (mañana)" : " (en " + dias + " días)");
        });
    }

    private static String capitalizar(String texto) {
        return texto.isEmpty() ? texto : texto.substring(0, 1).toUpperCase(ES) + texto.substring(1);
    }
}
