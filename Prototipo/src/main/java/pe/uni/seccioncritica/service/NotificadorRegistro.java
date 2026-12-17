package pe.uni.seccioncritica.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import pe.uni.seccioncritica.model.Cuenta;

/**
 * Sin servidor de correo: el registro anota a quién iba el aviso, nunca el enlace con su token.
 * En producción se usa {@link NotificadorBrevo} con {@code CORREO_PROVEEDOR=brevo}.
 */
@Component
@ConditionalOnProperty(name = "seccioncritica.correo.proveedor", havingValue = "registro", matchIfMissing = true)
public class NotificadorRegistro implements Notificador {
    private static final Logger log = LoggerFactory.getLogger(NotificadorRegistro.class);

    @Override
    public void enviarRecuperacion(Cuenta cuenta, String enlace) {
        // El enlace lleva un token que da acceso a la cuenta: nunca va al registro. En los perfiles local y demo
        // la pantalla "Activa tu cuenta" lo muestra; en producción se envía por correo (NotificadorBrevo).
        log.info("Correo de {} para {} <{}>: enlace generado (sin servidor de correo, no se envió)",
                cuenta.activa() ? "recuperación" : "activación", cuenta.codigo(), cuenta.correoOculto());
    }

    @Override
    public void avisarCambioDeClave(Cuenta cuenta) {
        log.info("Correo de aviso para {} <{}>: tu contraseña cambió", cuenta.codigo(), cuenta.correoOculto());
    }
}
