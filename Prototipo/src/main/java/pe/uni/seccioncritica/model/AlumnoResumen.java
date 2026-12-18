package pe.uni.seccioncritica.model;

/**
 * Fila del listado de alumnos del administrador. {@code correo} es nulo si el alumno no tiene cuenta;
 * {@code activa} indica que ya creó su contraseña y {@code habilitado} que el alumno no fue desactivado.
 */
public record AlumnoResumen(long id, String codigo, String nombre, int maxCreditos, String correo,
                            boolean activa, int creditos, boolean habilitado) {
    /** "AT" para "Torres Ríos, Ana" o "Ana Torres": lo que muestra el avatar. */
    public String iniciales() { return NombrePersona.iniciales(nombre); }
}
