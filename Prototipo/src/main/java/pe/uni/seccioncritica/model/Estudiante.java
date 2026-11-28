package pe.uni.seccioncritica.model;

public record Estudiante(long id, String nombre, String codigo, int maxCreditos, String carrera, int ciclo) {
    public String inicial() { return nombre.isEmpty() ? "?" : nombre.substring(0, 1); }

    /** "AT" para Ana Torres: lo que muestra el avatar. */
    public String iniciales() {
        var partes = nombre.strip().split("\\s+");
        if (partes.length == 0 || partes[0].isEmpty()) return "?";
        var iniciales = partes[0].substring(0, 1) + (partes.length > 1 ? partes[partes.length - 1].substring(0, 1) : "");
        return iniciales.toUpperCase();
    }

    public String primerNombre() { return nombre.strip().split("\\s+")[0]; }

    /** "5.° ciclo" */
    public String cicloTexto() { return ciclo + ".° ciclo"; }
}
