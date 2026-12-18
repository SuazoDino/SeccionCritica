package pe.uni.seccioncritica.service;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Código de estudiante UNI: 8 dígitos y una letra, como 20231324K. La letra puede escribirse en minúscula;
 * se guarda y compara en mayúscula. Cualquier otra forma (espacios internos, guiones, más o menos caracteres) se rechaza.
 */
public final class CodigoAlumno {

    public static final String PATRON_HTML = "[0-9]{8}[A-Za-z]";
    public static final String MENSAJE = "El código debe tener 8 dígitos y una letra, por ejemplo 20231324K.";
    private static final Pattern FORMATO = Pattern.compile("[0-9]{8}[A-Za-z]");

    private CodigoAlumno() { }

    /** El código en mayúsculas si tiene el formato; vacío si no. Solo se toleran espacios al inicio o al final. */
    public static Optional<String> normalizar(String valor) {
        if (valor == null) return Optional.empty();
        var codigo = valor.strip();
        return FORMATO.matcher(codigo).matches() ? Optional.of(codigo.toUpperCase(java.util.Locale.ROOT)) : Optional.empty();
    }
}
