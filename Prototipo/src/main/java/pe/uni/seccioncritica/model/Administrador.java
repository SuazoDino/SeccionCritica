package pe.uni.seccioncritica.model;

/** Credenciales de un administrador del portal. */
public record Administrador(long id, String usuario, String nombre, String claveHash, boolean bloqueada) {
}
