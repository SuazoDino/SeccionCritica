package pe.uni.seccioncritica.model;

public record Estudiante(long id, String nombre, String codigo, int maxCreditos, String carrera, int ciclo) {
    public String inicial() { return nombre.isEmpty() ? "?" : nombre.substring(0, 1); }

    /** "AT" para "Torres Ríos, Ana" o "Ana Torres": lo que muestra el avatar. */
    public String iniciales() { return NombrePersona.iniciales(nombre); }

    public String primerNombre() { return NombrePersona.primerNombre(nombre); }

    /** "5.° ciclo" */
    public String cicloTexto() { return ciclo + ".° ciclo"; }
}
