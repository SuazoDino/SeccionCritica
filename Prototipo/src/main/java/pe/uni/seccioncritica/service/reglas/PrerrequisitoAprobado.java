package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;
import pe.uni.seccioncritica.exception.PrerrequisitoNoCumplidoException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/** Si el curso tiene prerrequisito, debe estar aprobado. */
class PrerrequisitoAprobado implements ReglaMatricula {
    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        var curso = s.curso();
        if (!curso.tienePrerrequisito() || s.contexto().aprobados().contains(curso.prerrequisito())) return Optional.empty();
        var excepcion = new PrerrequisitoNoCumplidoException();
        return Optional.of(new Impedimento(EstadoSeccion.PRERREQUISITO, excepcion.getMessage(), excepcion));
    }
}
