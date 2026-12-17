package pe.uni.seccioncritica.model;

import java.util.List;

/**
 * Avance curricular del estudiante: lo aprobado, lo que lleva este período y lo pendiente (lo que ya puede llevar
 * y lo que aún requiere un prerrequisito).
 */
public record Avance(List<Curso> aprobados, List<Inscripcion> enCurso, List<Curso> porLlevar,
                     List<CursoNoHabilitado> bloqueados) {
    public Avance {
        aprobados = List.copyOf(aprobados);
        enCurso = List.copyOf(enCurso);
        porLlevar = List.copyOf(porLlevar);
        bloqueados = List.copyOf(bloqueados);
    }

    public int creditosAprobados() { return aprobados.stream().mapToInt(Curso::creditos).sum(); }
    public int creditosEnCurso() { return enCurso.stream().mapToInt(Inscripcion::creditos).sum(); }

    public int totalCursos() { return aprobados.size() + enCurso.size() + porLlevar.size() + bloqueados.size(); }

    /** Porcentaje de cursos aprobados sobre todos los del plan. */
    public int porcentaje() { return totalCursos() == 0 ? 0 : Math.round(100f * aprobados.size() / totalCursos()); }

    /** Porcentaje que se alcanzaría al aprobar lo que lleva este período. */
    public int porcentajeConEnCurso() {
        return totalCursos() == 0 ? 0 : Math.round(100f * (aprobados.size() + enCurso.size()) / totalCursos());
    }
}
