package pe.uni.seccioncritica.model;

/** Curso tal como lo ve el administrador: con su estado y cuántos alumnos lo tienen matriculado. */
public record CursoAdmin(long id, String codigo, String nombre, int creditos, Long prerrequisito, boolean activo,
                         int matriculados) {
    public boolean tienePrerrequisito() { return prerrequisito != null; }
}
