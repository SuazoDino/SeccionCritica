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

    /**
     * La situación como si el estudiante no estuviera en el curso: sin su matrícula, sus créditos ni sus clases.
     * Sirve para evaluar un cambio de sección con las mismas reglas que una matrícula nueva.
     */
    public ContextoEstudiante sinCurso(long cursoId) {
        var inscripcion = inscripcionPorCurso.get(cursoId);
        if (inscripcion == null) return this;
        var resto = new java.util.HashMap<>(inscripcionPorCurso);
        resto.remove(cursoId);
        return new ContextoEstudiante(estudiante, aprobados, resto, creditos - inscripcion.creditos(),
                agenda.stream().filter(e -> e.cursoId() != cursoId).toList());
    }
}
