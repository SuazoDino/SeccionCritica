package pe.uni.seccioncritica.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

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

    /** Un ciclo del plan con sus cursos aprobados: "Ciclo 1 · 7 cursos · 24 cr." en Mi avance. */
    public record GrupoCiclo(String titulo, List<Curso> cursos) {
        public GrupoCiclo {
            cursos = List.copyOf(cursos);
        }

        public int creditos() { return cursos.stream().mapToInt(Curso::creditos).sum(); }
    }

    /** Aprobados agrupados por ciclo (1, 2, 3…) y al final los electivos o cursos sin ciclo. */
    public List<GrupoCiclo> aprobadosPorCiclo() { return porCiclo(aprobados); }

    /** Lo que ya puede llevar, agrupado igual: el primer grupo es su ciclo actual. */
    public List<GrupoCiclo> porLlevarPorCiclo() { return porCiclo(porLlevar); }

    private static List<GrupoCiclo> porCiclo(List<Curso> cursosAgrupar) {
        Map<Integer, List<Curso>> porCiclo = new TreeMap<>();
        List<Curso> otros = new ArrayList<>();
        for (var c : cursosAgrupar) {
            if (c.electivo() || c.ciclo() == null) otros.add(c);
            else porCiclo.computeIfAbsent(c.ciclo(), k -> new ArrayList<>()).add(c);
        }
        var grupos = new LinkedHashMap<String, List<Curso>>();
        porCiclo.forEach((ciclo, cursos) -> grupos.put("Ciclo " + ciclo, cursos));
        if (!otros.isEmpty()) grupos.put(porCiclo.isEmpty() ? "Cursos" : "Electivos y otros", otros);
        return grupos.entrySet().stream().map(e -> new GrupoCiclo(e.getKey(), List.copyOf(e.getValue()))).toList();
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
