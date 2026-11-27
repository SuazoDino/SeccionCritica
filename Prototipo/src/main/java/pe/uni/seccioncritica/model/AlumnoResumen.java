package pe.uni.seccioncritica.model;

/** Fila del listado de alumnos del administrador. {@code correo} es nulo si el alumno no tiene cuenta. */
public record AlumnoResumen(long id, String codigo, String nombre, int maxCreditos, String correo,
                            boolean activa, int creditos) {
}
