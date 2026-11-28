package pe.uni.seccioncritica.model;

/** Datos del formulario "Nuevo alumno". La cuenta se crea sin contraseña, pendiente de activación. */
public record NuevoAlumno(String codigo, String nombre, Integer maxCreditos, String correo, String carrera, Integer ciclo) {
}
