package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;
import pe.uni.seccioncritica.exception.CupoNoDisponibleException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/**
 * Debe quedar una vacante. Si la sección tiene lista de espera, sus vacantes son de la fila: un pedido directo
 * no puede saltársela. Quien entra a la fila no necesita cupo.
 */
class CupoDisponible implements ReglaMatricula {
    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        if (s.origen() == Solicitud.Origen.UNIRSE_A_ESPERA) return Optional.empty();
        if (s.seccion().agotada())
            return Optional.of(new Impedimento(EstadoSeccion.LLENA, null, new CupoNoDisponibleException()));
        if ((s.origen() == Solicitud.Origen.DIRECTA || s.origen() == Solicitud.Origen.POR_COORDINACION) && s.enEspera() > 0)
            return Optional.of(new Impedimento(EstadoSeccion.LLENA, null, new CupoNoDisponibleException(
                    "Las vacantes de esta sección están reservadas para su lista de espera. Únete a la fila.")));
        return Optional.empty();
    }
}
