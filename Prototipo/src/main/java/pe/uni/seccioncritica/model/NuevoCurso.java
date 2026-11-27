package pe.uni.seccioncritica.model;

/** Datos del formulario "Nuevo curso". Los campos pueden llegar vacíos; los valida el servicio. */
public record NuevoCurso(String codigo, String nombre, Integer creditos, Long prerrequisito) {
}
