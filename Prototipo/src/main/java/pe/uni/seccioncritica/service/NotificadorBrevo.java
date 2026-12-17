package pe.uni.seccioncritica.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.HtmlUtils;
import pe.uni.seccioncritica.exception.CorreoNoEnviadoException;
import pe.uni.seccioncritica.model.Cuenta;

/**
 * Envía los correos con la API HTTP de Brevo (puerto 443). No usa SMTP porque muchos servicios gratuitos
 * (Render, Railway, Oracle, DigitalOcean) bloquean los puertos 25, 465 y 587.
 *
 * <p>El correo sale <b>después del commit</b>: el enlace solo se envía si su token quedó guardado, y la llamada
 * externa no retiene filas bloqueadas. Si el enlace no sale, se lanza {@link CorreoNoEnviadoException} para que
 * quien lo pidió lo sepa; un aviso de cambio de contraseña que falla solo queda en el registro.
 */
@Component
@ConditionalOnProperty(name = "seccioncritica.correo.proveedor", havingValue = "brevo")
public final class NotificadorBrevo implements Notificador {
    static final String API = "https://api.brevo.com";
    private static final Logger log = LoggerFactory.getLogger(NotificadorBrevo.class);

    private final RestClient http;
    private final String remitente;
    private final String nombreRemitente;

    public NotificadorBrevo(@Value("${seccioncritica.correo.brevo-api-key:}") String clave,
                            @Value("${seccioncritica.correo.remitente:}") String remitente,
                            @Value("${seccioncritica.correo.remitente-nombre:Matrícula}") String nombreRemitente) {
        this(RestClient.builder().requestFactory(fabrica()), clave, remitente, nombreRemitente);
    }

    NotificadorBrevo(RestClient.Builder builder, String clave, String remitente, String nombreRemitente) {
        if (clave.isBlank() || remitente.isBlank())
            throw new IllegalStateException("Con CORREO_PROVEEDOR=brevo debes definir BREVO_API_KEY y CORREO_REMITENTE.");
        this.http = builder.baseUrl(API).defaultHeader("api-key", clave.strip()).build();
        this.remitente = remitente.strip();
        this.nombreRemitente = nombreRemitente.strip();
    }

    private static SimpleClientHttpRequestFactory fabrica() {
        var fabrica = new SimpleClientHttpRequestFactory();
        fabrica.setConnectTimeout(Duration.ofSeconds(5));
        fabrica.setReadTimeout(Duration.ofSeconds(10));
        return fabrica;
    }

    @Override
    public void enviarRecuperacion(Cuenta cuenta, String enlace) {
        boolean activacion = !cuenta.activa();
        var asunto = activacion ? "Activa tu cuenta de matrícula" : "Restablece tu contraseña de matrícula";
        var intro = activacion
                ? "Ya tienes una cuenta en el portal de matrícula. Para entrar, crea tu contraseña con este enlace:"
                : "Recibimos un pedido para cambiar tu contraseña. Para crear una nueva, usa este enlace:";
        var vigencia = activacion ? "Vence en " + CuentaService.VIGENCIA_ACTIVACION.toHours() + " horas"
                : "Vence en " + CuentaService.VIGENCIA_ENLACE.toMinutes() + " minutos";
        var boton = activacion ? "Crear mi contraseña" : "Cambiar mi contraseña";
        var html = """
                <div style="font-family:Arial,sans-serif;max-width:520px;color:#1d2b27;line-height:1.5">
                  <p>Hola, {nombre}:</p>
                  <p>{intro}</p>
                  <p style="margin:28px 0"><a href="{enlace}" style="background:#155c4b;color:#ffffff;padding:12px 22px;\
                border-radius:6px;text-decoration:none;font-weight:bold">{boton}</a></p>
                  <p>Tu usuario es tu código de alumno: <b>{codigo}</b>.</p>
                  <p style="color:#5b6b64;font-size:13px">{vigencia} y solo puede usarse una vez. Si el botón no funciona, \
                copia esta dirección en tu navegador:<br>{enlace}</p>
                  <p style="color:#5b6b64;font-size:13px">Si no esperabas este correo, ignóralo: tu cuenta no cambia.</p>
                </div>""".replace("{nombre}", e(primerNombre(cuenta.nombre()))).replace("{intro}", e(intro))
                .replace("{boton}", e(boton)).replace("{codigo}", e(cuenta.codigo())).replace("{vigencia}", e(vigencia))
                .replace("{enlace}", e(enlace));
        var texto = "Hola, " + primerNombre(cuenta.nombre()) + ":\n\n" + intro + "\n\n" + enlace + "\n\nTu usuario es tu código de alumno: "
                + cuenta.codigo() + ".\n" + vigencia + " y solo puede usarse una vez.\n\nSi no esperabas este correo, ignóralo.";
        despuesDelCommit(() -> enviar(cuenta, asunto, html, texto, true));
    }

    @Override
    public void avisarCambioDeClave(Cuenta cuenta) {
        var asunto = "Tu contraseña de matrícula cambió";
        var texto = "Hola, " + primerNombre(cuenta.nombre()) + ":\n\nLa contraseña de tu cuenta " + cuenta.codigo()
                + " acaba de cambiar. Si no fuiste tú, usa \"¿Olvidaste tu contraseña?\" en la página de ingreso "
                + "y avisa a la coordinación académica.";
        var html = "<div style=\"font-family:Arial,sans-serif;max-width:520px;color:#1d2b27;line-height:1.5\"><p>"
                + e(texto).replace("\n\n", "</p><p>") + "</p></div>";
        despuesDelCommit(() -> enviar(cuenta, asunto, html, texto, false));
    }

    private static void despuesDelCommit(Runnable envio) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            envio.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() { envio.run(); }
        });
    }

    private void enviar(Cuenta cuenta, String asunto, String html, String texto, boolean obligatorio) {
        var cuerpo = Map.of(
                "sender", Map.of("email", remitente, "name", nombreRemitente),
                "to", List.of(Map.of("email", cuenta.correo(), "name", cuenta.nombre())),
                "subject", asunto,
                "htmlContent", html,
                "textContent", texto);
        try {
            http.post().uri("/v3/smtp/email").contentType(MediaType.APPLICATION_JSON).body(cuerpo)
                    .retrieve().toBodilessEntity();
            log.info("evento=correo_enviado estudianteId={} para={} asunto=\"{}\"", cuenta.estudianteId(),
                    cuenta.correoOculto(), asunto);
        } catch (RestClientException ex) {
            log.error("evento=correo_fallido estudianteId={} para={} motivo={}", cuenta.estudianteId(),
                    cuenta.correoOculto(), ex.getMessage());
            if (obligatorio) throw new CorreoNoEnviadoException();
        }
    }

    private static String primerNombre(String nombre) {
        var limpio = nombre == null ? "" : nombre.strip();
        int espacio = limpio.indexOf(' ');
        return espacio > 0 ? limpio.substring(0, espacio) : limpio;
    }

    private static String e(String texto) { return HtmlUtils.htmlEscape(texto, "UTF-8"); }
}
