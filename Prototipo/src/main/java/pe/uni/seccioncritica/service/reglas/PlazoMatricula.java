package pe.uni.seccioncritica.service.reglas;

import java.time.LocalDate;
import java.util.Optional;

/** Decide si hoy se puede pedir matrícula. Lo implementa el calendario académico que administra la coordinación. */
public interface PlazoMatricula {
    /** @return el motivo por el que la matrícula está cerrada, o vacío si está abierta */
    Optional<String> motivoCierre(LocalDate hoy);
}
