package pe.uni.seccioncritica.service.reglas;

import java.util.List;
import java.util.Map;
import java.util.Set;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.EventoAgenda;
import pe.uni.seccioncritica.model.Inscripcion;

/**
 * Situación académica del estudiante que las reglas necesitan. Se calcula una vez (dentro de la transacción
 * de la matrícula, o una vez para toda la oferta) y se reutiliza para cada sección evaluada.
 *
 * @param inscripcionPorCurso matrícula activa del estudiante en cada curso, por id de curso
 */
public record ContextoEstudiante(Estudiante estudiante, Set<Long> aprobados,
                                 Map<Long, Inscripcion> inscripcionPorCurso, int creditos, List<EventoAgenda> agenda) {
    public ContextoEstudiante {
        aprobados = Set.copyOf(aprobados);
        inscripcionPorCurso = Map.copyOf(inscripcionPorCurso);
        agenda = List.copyOf(agenda);
    }
    public int creditosLibres() { return estudiante.maxCreditos() - creditos; }
}
