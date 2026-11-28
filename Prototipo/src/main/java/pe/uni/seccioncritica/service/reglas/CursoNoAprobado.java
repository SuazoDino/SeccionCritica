package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/** No se puede llevar de nuevo un curso ya aprobado. */
class CursoNoAprobado implements ReglaMatricula {
    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        if (!s.contexto().aprobados().contains(s.curso().id())) return Optional.empty();
        var mensaje = "Ya aprobaste este curso; no puedes volver a matricularte.";
        return Optional.of(new Impedimento(EstadoSeccion.YA_APROBADO, mensaje, new MatriculaRechazadaException(mensaje)));
    }
}
