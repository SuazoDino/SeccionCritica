package pe.uni.seccioncritica.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Cada cierto tiempo asigna las vacantes reservadas para una lista de espera cuyo candidato estaba ocupado
 * al liberarse la vacante. Normalmente no encuentra nada: la asignación ocurre en el mismo retiro.
 */
@Component
class BarridoListaEspera {
    private static final Logger log = LoggerFactory.getLogger(BarridoListaEspera.class);

    private final MatriculaService matricula;

    BarridoListaEspera(MatriculaService matricula) { this.matricula = matricula; }

    @Scheduled(fixedDelayString = "${seccioncritica.espera.barrido}", initialDelayString = "${seccioncritica.espera.barrido}")
    void barrer() {
        try {
            matricula.atenderListasDeEspera();
        } catch (TransientDataAccessException e) {
            // Contención momentánea: el siguiente barrido lo vuelve a intentar.
            log.warn("evento=barrido_espera_pospuesto causa={}", e.toString());
        }
    }
}
