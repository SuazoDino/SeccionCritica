package pe.uni.seccioncritica.model;

/** Curso que el estudiante aún no puede llevar porque le falta aprobar su prerrequisito. */
public record CursoNoHabilitado(String codigo, String nombre, int creditos, String requisitoCodigo, String requisitoNombre) {
    public String motivo() { return "Requiere aprobar " + requisitoCodigo + " · " + requisitoNombre; }
}
