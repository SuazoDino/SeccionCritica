package pe.uni.seccioncritica.model;

/** Datos editables de un curso. El código no cambia: lo usan la oferta, el historial y la constancia. */
public record EdicionCurso(String nombre, Integer creditos, Long prerrequisito) {
}
