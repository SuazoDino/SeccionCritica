package pe.uni.seccioncritica.service.reglas;

import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/**
 * Motivo por el que una regla no deja matricularse. Sirve a los dos usos: la oferta muestra {@code estado} y
 * {@code motivo}; la matrícula lanza {@code excepcion}.
 */
public record Impedimento(EstadoSeccion estado, String motivo, MatriculaRechazadaException excepcion) {
}
