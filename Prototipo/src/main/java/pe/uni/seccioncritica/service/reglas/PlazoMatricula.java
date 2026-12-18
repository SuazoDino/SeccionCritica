package pe.uni.seccioncritica.service.reglas;

import java.time.LocalDateTime;
import java.util.Optional;

/** Decide si en este momento se puede pedir matrícula. Lo implementa el calendario que administra la coordinación. */
public interface PlazoMatricula {
    /**
     * @param ahora fecha y hora de Lima
     * @return el motivo por el que la matrícula está cerrada, o vacío si está abierta
     */
    Optional<String> motivoCierre(LocalDateTime ahora);
}
