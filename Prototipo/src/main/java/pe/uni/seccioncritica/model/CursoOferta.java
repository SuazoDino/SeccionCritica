package pe.uni.seccioncritica.model;

import java.util.List;

public record CursoOferta(Curso curso, List<SeccionOferta> secciones) {
    public CursoOferta { secciones = List.copyOf(secciones); }
    /** Sección en la que el estudiante está matriculado, o {@code null}. */
    public String seccionMatriculada() {
        return secciones.stream().filter(s -> s.estado() == EstadoSeccion.MATRICULADO)
                .map(s -> s.seccion().nombre()).findFirst().orElse(null);
    }

    public boolean matriculado() { return seccionMatriculada() != null; }

    /** Id de la sección en la que está matriculado, o {@code null}: el origen de un cambio de sección. */
    public Long seccionMatriculadaId() {
        return secciones.stream().filter(s -> s.estado() == EstadoSeccion.MATRICULADO)
                .map(s -> s.seccion().id()).findFirst().orElse(null);
    }

    /** Está matriculado y hay otra sección del curso a la que puede cambiarse ahora. */
    public boolean cambioPosible() { return secciones.stream().anyMatch(s -> s.estado() == EstadoSeccion.CAMBIO_POSIBLE); }

    public boolean disponible() { return secciones.stream().anyMatch(s -> s.estado() == EstadoSeccion.DISPONIBLE); }

    public boolean enEspera() { return secciones.stream().anyMatch(SeccionOferta::esperando); }

    /** Filtro de la oferta: matriculado, disponible o no disponible (sirve para buscar sin recargar). */
    public String filtro() { return matriculado() ? "matriculado" : disponible() ? "disponible" : "otro"; }
}
