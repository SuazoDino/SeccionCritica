package pe.uni.seccioncritica.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import pe.uni.seccioncritica.model.Cuenta;

/**
 * El prototipo no tiene servidor de correo: los avisos quedan en el registro de la aplicación.
 * Para enviarlos de verdad basta otra implementación de {@link Notificador} con spring-boot-starter-mail.
 */
@Component
public class NotificadorRegistro implements Notificador {
    private static final Logger log = LoggerFactory.getLogger(NotificadorRegistro.class);

    @Override
    public void enviarRecuperacion(Cuenta cuenta, String enlace) {
        log.info("Correo de {} para {} <{}>: {}", cuenta.activa() ? "recuperación" : "activación",
                cuenta.codigo(), cuenta.correoOculto(), enlace);
    }

    @Override
    public void avisarCambioDeClave(Cuenta cuenta) {
        log.info("Correo de aviso para {} <{}>: tu contraseña cambió", cuenta.codigo(), cuenta.correoOculto());
    }
}
