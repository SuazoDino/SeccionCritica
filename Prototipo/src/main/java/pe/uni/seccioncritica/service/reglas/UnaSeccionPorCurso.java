package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/** Un estudiante está en a lo más una sección de cada curso. */
class UnaSeccionPorCurso implements ReglaMatricula {
    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        var inscripcion = s.contexto().inscripcionPorCurso().get(s.curso().id());
        if (inscripcion == null) return Optional.empty();
        var excepcion = new MatriculaRechazadaException("Ya estás matriculado en una sección de este curso.");
        if (inscripcion.seccionId() == s.seccion().id())
            return Optional.of(new Impedimento(EstadoSeccion.MATRICULADO, null, excepcion));
        return Optional.of(new Impedimento(EstadoSeccion.OTRA_SECCION,
                "Ya estás en la sección " + inscripcion.seccion() + ".", excepcion));
    }
}
