package pe.uni.seccioncritica.model;

/** Un alumno matriculado o en espera, tal como se exporta a CSV. */
public record FilaListado(String codigoCurso, String curso, String seccion, String codigo, String nombre, String correo) {
}
