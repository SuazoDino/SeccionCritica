package pe.uni.seccioncritica.model;

/**
 * Fila del listado de alumnos del administrador. {@code correo} es nulo si el alumno no tiene cuenta;
 * {@code activa} indica que ya creó su contraseña y {@code habilitado} que el alumno no fue desactivado.
 */
public record AlumnoResumen(long id, String codigo, String nombre, int maxCreditos, String correo,
                            boolean activa, int creditos, boolean habilitado) {
    /** "AT" para Ana Torres: lo que muestra el avatar. */
    public String iniciales() {
        var partes = nombre.strip().split("\\s+");
        if (partes.length == 0 || partes[0].isEmpty()) return "?";
        var iniciales = partes[0].substring(0, 1) + (partes.length > 1 ? partes[partes.length - 1].substring(0, 1) : "");
        return iniciales.toUpperCase();
    }
}
