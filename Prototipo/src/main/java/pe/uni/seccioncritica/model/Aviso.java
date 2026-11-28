package pe.uni.seccioncritica.model;

/**
 * Aviso de la página de inicio, calculado con los datos del estudiante (no es texto fijo).
 * @param tono    {@code exito}, {@code alerta} o {@code info}: define el color
 * @param enlace  a dónde lleva la acción, o {@code null} si no tiene
 */
public record Aviso(String tono, String titulo, String texto, String enlace, String accion) {
    public static Aviso info(String titulo, String texto) { return new Aviso("info", titulo, texto, null, null); }
}
