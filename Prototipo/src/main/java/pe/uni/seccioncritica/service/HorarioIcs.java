package pe.uni.seccioncritica.service;

import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import org.springframework.stereotype.Service;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.model.EventoAgenda;

/**
 * Horario del estudiante en formato iCalendar (RFC 5545), para importarlo en Google Calendar, Outlook o el
 * calendario del celular. Cada sesión es un evento semanal desde la primera semana de clases.
 */
@Service
public class HorarioIcs {
    /** Semanas de clase de un período regular. */
    static final int SEMANAS = 16;
    private static final DateTimeFormatter LOCAL = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'");

    private final MatriculaService matricula;
    private final CalendarioAcademico calendario;

    public HorarioIcs(MatriculaService matricula, CalendarioAcademico calendario) {
        this.matricula = matricula;
        this.calendario = calendario;
    }

    public byte[] generar(long estudianteId, ZonedDateTime ahora) {
        var agenda = matricula.agenda(estudianteId);
        if (agenda.isEmpty()) throw new DatosInvalidosException("Aún no tienes cursos matriculados para exportar.");
        var inicioClases = calendario.configuracion().clasesInicio();
        var sello = ahora.withZoneSameInstant(java.time.ZoneOffset.UTC).format(UTC);
        var ics = new StringBuilder();
        linea(ics, "BEGIN:VCALENDAR");
        linea(ics, "VERSION:2.0");
        linea(ics, "PRODID:-//Seccion Critica//Horario de matricula//ES");
        linea(ics, "CALSCALE:GREGORIAN");
        linea(ics, "X-WR-CALNAME:" + texto("Horario " + calendario.periodo()));
        // Lima no tiene horario de verano: una sola regla basta.
        linea(ics, "BEGIN:VTIMEZONE");
        linea(ics, "TZID:America/Lima");
        linea(ics, "BEGIN:STANDARD");
        linea(ics, "DTSTART:19700101T000000");
        linea(ics, "TZOFFSETFROM:-0500");
        linea(ics, "TZOFFSETTO:-0500");
        linea(ics, "TZNAME:-05");
        linea(ics, "END:STANDARD");
        linea(ics, "END:VTIMEZONE");
        for (var clase : agenda) evento(ics, clase, primerDia(inicioClases, clase.dia()), estudianteId, sello);
        linea(ics, "END:VCALENDAR");
        return ics.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void evento(StringBuilder ics, EventoAgenda clase, LocalDate dia, long estudianteId, String sello) {
        var inicio = dia.atStartOfDay().plusMinutes(clase.inicio());
        var fin = dia.atStartOfDay().plusMinutes(clase.fin());
        linea(ics, "BEGIN:VEVENT");
        linea(ics, "UID:sesion-" + clase.id() + "-estudiante-" + estudianteId + "@seccion-critica");
        linea(ics, "DTSTAMP:" + sello);
        linea(ics, "DTSTART;TZID=America/Lima:" + inicio.format(LOCAL));
        linea(ics, "DTEND;TZID=America/Lima:" + fin.format(LOCAL));
        linea(ics, "RRULE:FREQ=WEEKLY;COUNT=" + SEMANAS);
        linea(ics, "SUMMARY:" + texto(clase.codigo() + " " + clase.curso() + " · " + clase.tipo().etiqueta()));
        linea(ics, "DESCRIPTION:" + texto("Sección " + clase.seccion() + " · " + clase.tipo().etiqueta()));
        linea(ics, "END:VEVENT");
    }

    /** Primer día de la semana indicada (1 = lunes) a partir del inicio de clases. */
    static LocalDate primerDia(LocalDate inicioClases, int dia) {
        return inicioClases.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(dia)));
    }

    /** Escapa un texto según RFC 5545: barra invertida, punto y coma, coma y saltos de línea. */
    static String texto(String valor) {
        return valor.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n");
    }

    /** Escribe una línea con CRLF, plegándola a 75 octetos como exige el formato (sin partir un carácter UTF-8). */
    static void linea(StringBuilder ics, String contenido) {
        int octetos = 0;
        for (int i = 0; i < contenido.length(); ) {
            int punto = contenido.codePointAt(i);
            int largo = new String(Character.toChars(punto)).getBytes(StandardCharsets.UTF_8).length;
            if (octetos + largo > 75) {
                ics.append("\r\n ");
                octetos = 1;
            }
            ics.appendCodePoint(punto);
            octetos += largo;
            i += Character.charCount(punto);
        }
        ics.append("\r\n");
    }
}
