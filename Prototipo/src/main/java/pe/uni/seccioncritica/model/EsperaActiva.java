package pe.uni.seccioncritica.model;

/** Lista de espera en la que está el estudiante, con su puesto actual. */
public record EsperaActiva(String codigo, String curso, String seccion, int posicion) {
}
