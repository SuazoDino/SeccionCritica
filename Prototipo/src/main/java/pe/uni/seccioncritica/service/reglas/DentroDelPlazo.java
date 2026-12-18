package pe.uni.seccioncritica.service.reglas;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Optional;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/**
 * Solo se pide matrícula o lista de espera mientras la matrícula está abierta. Dos excepciones: la asignación
 * desde la lista de espera (el estudiante pidió a tiempo) y la matrícula excepcional que hace la coordinación.
 */
class DentroDelPlazo implements ReglaMatricula {
    private final PlazoMatricula plazo;
    private final Clock reloj;

    DentroDelPlazo(PlazoMatricula plazo, Clock reloj) {
        this.plazo = plazo;
        this.reloj = reloj;
    }

    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        if (s.origen() == Solicitud.Origen.DESDE_ESPERA || s.origen() == Solicitud.Origen.POR_COORDINACION)
            return Optional.empty();
        return plazo.motivoCierre(LocalDateTime.now(reloj)).map(mensaje ->
                new Impedimento(EstadoSeccion.FUERA_DE_PLAZO, mensaje, new MatriculaRechazadaException(mensaje)));
    }
}
