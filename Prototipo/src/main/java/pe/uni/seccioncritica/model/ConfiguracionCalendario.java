package pe.uni.seccioncritica.model;

import java.time.LocalDate;

/** Modo y fechas del período de matrícula. */
public record ConfiguracionCalendario(ModoMatricula modo, LocalDate matriculaInicio, LocalDate matriculaFin,
                                      LocalDate retiroLimite, LocalDate clasesInicio) {
}
