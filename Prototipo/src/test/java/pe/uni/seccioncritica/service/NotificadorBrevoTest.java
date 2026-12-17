package pe.uni.seccioncritica.service;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;
import pe.uni.seccioncritica.exception.CorreoNoEnviadoException;
import pe.uni.seccioncritica.model.Cuenta;

/** Envío por la API de Brevo contra un servidor simulado: contenido, momento del envío y fallos. */
class NotificadorBrevoTest {
    static final Cuenta PENDIENTE = new Cuenta(6, "20230006F", "Carla <b>Ríos</b>", "carla.rios@uni.pe", null, false);
    static final Cuenta ACTIVA = new Cuenta(1, "20230001A", "Ana Torres", "ana.torres@uni.pe", "hash", false);
    static final String ENLACE = "https://matricula.example/restablecer?token=abc&x=1";

    MockRestServiceServer brevo;
    NotificadorBrevo notificador;

    @BeforeEach
    void preparar() {
        var builder = RestClient.builder();
        brevo = MockRestServiceServer.bindTo(builder).build();
        notificador = new NotificadorBrevo(builder, "clave-secreta", "coordinacion@gmail.com", "Matrícula UNI");
    }

    @AfterEach
    void limpiar() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) TransactionSynchronizationManager.clearSynchronization();
    }

    @Test
    void elEnlaceDeActivacionLlegaAlCorreoInstitucional() {
        brevo.expect(requestTo("https://api.brevo.com/v3/smtp/email"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "clave-secreta"))
                .andExpect(jsonPath("$.to[0].email").value("carla.rios@uni.pe"))
                .andExpect(jsonPath("$.sender.email").value("coordinacion@gmail.com"))
                .andExpect(jsonPath("$.sender.name").value("Matrícula UNI"))
                .andExpect(jsonPath("$.subject").value("Activa tu cuenta de matrícula"))
                .andExpect(jsonPath("$.textContent").value(allOf(containsString(ENLACE), containsString("20230006F"),
                        containsString("72 horas"))))
                // El nombre y el enlace van escapados en el HTML.
                .andExpect(jsonPath("$.htmlContent").value(allOf(containsString("Carla"), not(containsString("<b>Ríos")),
                        containsString("token=abc&amp;x=1"), containsString("Crear mi contraseña"))))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"messageId\":\"1\"}"));
        notificador.enviarRecuperacion(PENDIENTE, ENLACE);
        brevo.verify();
    }

    @Test
    void dentroDeUnaTransaccionElCorreoSaleRecienAlConfirmarse() {
        TransactionSynchronizationManager.initSynchronization();
        brevo.expect(jsonPath("$.subject").value("Restablece tu contraseña de matrícula"))
                .andRespond(withStatus(HttpStatus.CREATED));
        notificador.enviarRecuperacion(ACTIVA, ENLACE);
        assertEquals(1, TransactionSynchronizationManager.getSynchronizations().size(), "quedó pendiente del commit");

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        brevo.verify();
    }

    @Test
    void siElEnlaceNoSaleQuienLoPidioSeEntera() {
        brevo.expect(requestTo("https://api.brevo.com/v3/smtp/email")).andRespond(withServerError());
        assertThrows(CorreoNoEnviadoException.class, () -> notificador.enviarRecuperacion(PENDIENTE, ENLACE));
    }

    @Test
    void unAvisoQueFallaNoRevierteElCambioDeClave() {
        brevo.expect(jsonPath("$.subject").value("Tu contraseña de matrícula cambió"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        notificador.avisarCambioDeClave(ACTIVA);
        brevo.verify();
    }

    @Test
    void sinClaveORemitenteNoArranca() {
        assertThrows(IllegalStateException.class, () -> new NotificadorBrevo(RestClient.builder(), "", "a@gmail.com", "x"));
        assertThrows(IllegalStateException.class, () -> new NotificadorBrevo("clave", " ", "x"));
    }
}
