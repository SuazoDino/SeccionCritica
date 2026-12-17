package pe.uni.seccioncritica.model;

/** Datos editables de un alumno. El código no cambia: es su usuario de acceso. */
public record EdicionAlumno(String nombre, String correo, String carrera, Integer ciclo, Integer maxCreditos) {
}
