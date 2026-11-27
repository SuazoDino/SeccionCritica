package pe.uni.seccioncritica.exception;

/** Un dato ingresado en un formulario no es válido; no se guardó nada. */
public class DatosInvalidosException extends SeccionCriticaException {
    public DatosInvalidosException(String mensaje) { super(mensaje); }
}
