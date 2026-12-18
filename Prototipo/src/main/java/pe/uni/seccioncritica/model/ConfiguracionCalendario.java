package pe.uni.seccioncritica.model;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Modo, fechas y horas del período de matrícula. La matrícula abre el {@code matriculaInicio} a la
 * {@code horaApertura} y cierra el {@code matriculaFin} a la {@code horaCierre} (hora de Lima), como en la UNI,
 * donde abre a una hora anunciada. Sin hora, abre a las 00:00 y cierra a las 23:59.
 */
public record ConfiguracionCalendario(ModoMatricula modo, LocalDate matriculaInicio, LocalDate matriculaFin,
                                      LocalDate retiroLimite, LocalDate clasesInicio,
                                      LocalTime horaApertura, LocalTime horaCierre) {
    public static final LocalTime APERTURA_POR_DEFECTO = LocalTime.MIDNIGHT;
    public static final LocalTime CIERRE_POR_DEFECTO = LocalTime.of(23, 59);

    public ConfiguracionCalendario {
        if (horaApertura == null) horaApertura = APERTURA_POR_DEFECTO;
        if (horaCierre == null) horaCierre = CIERRE_POR_DEFECTO;
    }

    public ConfiguracionCalendario(ModoMatricula modo, LocalDate matriculaInicio, LocalDate matriculaFin,
                                   LocalDate retiroLimite, LocalDate clasesInicio) {
        this(modo, matriculaInicio, matriculaFin, retiroLimite, clasesInicio, null, null);
    }

    /** Momento exacto en que abre la matrícula (vacío si falta la fecha). */
    public LocalDateTime apertura() {
        return matriculaInicio == null ? null : matriculaInicio.atTime(horaApertura);
    }

    /** Último minuto en que se puede pedir matrícula: hasta las {@code horaCierre}:59 inclusive. */
    public LocalDateTime cierre() {
        return matriculaFin == null ? null : matriculaFin.atTime(horaCierre).plusSeconds(59);
    }
}
