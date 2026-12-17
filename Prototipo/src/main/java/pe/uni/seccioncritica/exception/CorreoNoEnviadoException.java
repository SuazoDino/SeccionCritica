package pe.uni.seccioncritica.exception;

/** El servicio de correo no aceptó el mensaje: el enlace quedó creado, pero no llegó al alumno. */
public class CorreoNoEnviadoException extends SeccionCriticaException {
    public CorreoNoEnviadoException() {
        super("No se pudo enviar el correo. Intenta de nuevo en unos minutos.");
    }
}
