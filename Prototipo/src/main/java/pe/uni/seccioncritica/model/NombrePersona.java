package pe.uni.seccioncritica.model;

/**
 * Lee el nombre de un alumno en el formato de las nóminas de la UNI, "Apellidos, Nombres" (por ejemplo
 * "Torres Ríos, Ana Lucía"). Sin coma se toma como "Nombres Apellidos" ("Ana Torres"), como en los datos antiguos.
 */
public final class NombrePersona {
    private NombrePersona() {
    }

    /** "Ana" tanto para "Torres Ríos, Ana Lucía" como para "Ana Torres": el que se usa en el saludo. */
    public static String primerNombre(String nombre) {
        var palabras = palabras(nombres(nombre));
        return palabras.length == 0 ? "" : palabras[0];
    }

    /** "AT": inicial del primer nombre y del primer apellido (o del último, sin coma). */
    public static String iniciales(String nombre) {
        var limpio = nombre == null ? "" : nombre.strip();
        int coma = limpio.indexOf(',');
        String primera;
        String segunda;
        if (coma >= 0) {
            primera = primeraLetra(primerNombre(limpio));
            var apellidos = palabras(limpio.substring(0, coma));
            segunda = apellidos.length == 0 ? "" : primeraLetra(apellidos[0]);
        } else {
            var partes = palabras(limpio);
            primera = partes.length == 0 ? "" : primeraLetra(partes[0]);
            segunda = partes.length > 1 ? primeraLetra(partes[partes.length - 1]) : "";
        }
        var resultado = (primera + segunda).toUpperCase();
        return resultado.isEmpty() ? "?" : resultado;
    }

    private static String nombres(String nombre) {
        var limpio = nombre == null ? "" : nombre.strip();
        int coma = limpio.indexOf(',');
        return coma >= 0 ? limpio.substring(coma + 1) : limpio;
    }

    private static String[] palabras(String texto) {
        var limpio = texto.strip();
        return limpio.isEmpty() ? new String[0] : limpio.split("\\s+");
    }

    private static String primeraLetra(String palabra) {
        return palabra.isEmpty() ? "" : palabra.substring(0, 1);
    }
}
