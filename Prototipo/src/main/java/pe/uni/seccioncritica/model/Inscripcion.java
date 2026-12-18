package pe.uni.seccioncritica.model;

/** Matrícula activa de un estudiante, tal como se lista en "Mis matrículas". */
public record Inscripcion(long seccionId, String seccion, String codigo, String curso, int creditos, long cursoId,
                          String docente) {
    /** Inscripción en una sección sin docente asignado. */
    public Inscripcion(long seccionId, String seccion, String codigo, String curso, int creditos, long cursoId) {
        this(seccionId, seccion, codigo, curso, creditos, cursoId, null);
    }
}
