package pe.uni.seccioncritica.model;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;

/** Fecha del calendario académico, con cuántos días faltan respecto de {@code hoy}. */
public record FechaClave(String nombre, LocalDate fecha, LocalDate hoy) {
    private static final Locale ES = Locale.forLanguageTag("es-PE");

    public long dias() { return ChronoUnit.DAYS.between(hoy, fecha); }

    public boolean pasada() { return dias() < 0; }

    public String dia() { return String.valueOf(fecha.getDayOfMonth()); }

    public String mes() { return fecha.format(DateTimeFormatter.ofPattern("MMM", ES)).replace(".", "").toUpperCase(ES); }

    public String cuando() {
        long d = dias();
        if (d == 0) return "Hoy";
        if (d == 1) return "Mañana";
        if (d > 1) return "En " + d + " días";
        return "Ya pasó";
    }
}
