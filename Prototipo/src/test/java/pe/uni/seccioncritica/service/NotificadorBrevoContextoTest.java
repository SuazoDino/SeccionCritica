package pe.uni.seccioncritica.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** La aplicación completa arranca con el correo de Brevo, como en producción (sin enviar nada). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:brevo;DB_CLOSE_DELAY=-1",
        "seccioncritica.correo.proveedor=brevo",
        "seccioncritica.correo.brevo-api-key=xkeysib-prueba",
        "seccioncritica.correo.remitente=remitente@example.com"})
class NotificadorBrevoContextoTest {

    @Autowired
    Notificador notificador;

    @Test
    void elContextoUsaBrevoCuandoEsElProveedor() {
        assertThat(notificador).isInstanceOf(NotificadorBrevo.class);
    }
}
