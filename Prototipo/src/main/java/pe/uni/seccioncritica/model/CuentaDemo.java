package pe.uni.seccioncritica.model;

/** Cuenta que la pantalla de acceso ofrece en modo demostración. */
public record CuentaDemo(String usuario, String nombre, boolean administrador, boolean activa) {
    public String inicial() { return nombre.isEmpty() ? "?" : nombre.substring(0, 1); }
}
