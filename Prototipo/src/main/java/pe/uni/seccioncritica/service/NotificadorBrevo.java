package pe.uni.seccioncritica.service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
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

    // Hay dos constructores (el otro es para las pruebas): sin @Autowired Spring no sabe cuál usar y la app no arranca.
    @Autowired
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
        var cuerpo = """
                <p style="margin:0 0 16px">{intro}</p>
                <table role="presentation" cellpadding="0" cellspacing="0" style="margin:26px 0"><tr>
                <td style="background:#165c4e;border-radius:8px"><a href="{enlace}" style="display:inline-block;\
                padding:14px 28px;color:#ffffff;font-weight:bold;font-size:16px;text-decoration:none">{boton}</a></td></tr></table>
                <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#f6f7f2;\
                border:1px solid #dce2d8;border-radius:8px"><tr><td style="padding:14px 18px">
                <div style="font-size:12px;color:#5b6b64;text-transform:uppercase;letter-spacing:.06em">Tu usuario</div>
                <div style="font-size:22px;font-weight:bold;letter-spacing:.08em;color:#142e2c">{codigo}</div>
                <div style="font-size:13px;color:#5b6b64">Es tu código de alumno.</div></td></tr></table>
                <p style="margin:22px 0 0;font-size:13px;color:#5b6b64">{vigencia} y solo puede usarse una vez. \
                Si el botón no funciona, copia esta dirección en tu navegador:</p>
                <p style="margin:6px 0 0;font-size:12px;word-break:break-all"><a href="{enlace}" \
                style="color:#165c4e">{enlace}</a></p>""".replace("{intro}", e(intro)).replace("{boton}", e(boton))
                .replace("{codigo}", e(cuenta.codigo())).replace("{vigencia}", e(vigencia)).replace("{enlace}", e(enlace));
        var html = marco(asunto, primerNombre(cuenta.nombre()), cuerpo,
                "Si no esperabas este correo, ignóralo: tu cuenta no cambia.");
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
        var cuerpo = "<p style=\"margin:0 0 16px\">La contraseña de tu cuenta <b>" + e(cuenta.codigo())
                + "</b> acaba de cambiar.</p><p style=\"margin:0\">Si no fuiste tú, usa <b>¿Olvidaste tu contraseña?</b> "
                + "en la página de ingreso y avisa a la coordinación académica.</p>";
        var html = marco(asunto, primerNombre(cuenta.nombre()), cuerpo, "Aviso automático de seguridad de tu cuenta.");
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
            Metricas.correo("enviado");
            log.info("evento=correo_enviado estudianteId={} para={} asunto=\"{}\"", cuenta.estudianteId(),
                    cuenta.correoOculto(), asunto);
        } catch (RestClientException ex) {
            Metricas.correo("fallido");
            log.error("evento=correo_fallido estudianteId={} para={} motivo={}", cuenta.estudianteId(),
                    cuenta.correoOculto(), ex.getMessage());
            if (obligatorio) throw new CorreoNoEnviadoException();
        }
    }

    /**
     * Marco común de los correos: tablas y estilos en línea, que es lo que respetan Gmail y Outlook.
     * El título y el pie son texto fijo; el nombre se escapa aquí y el cuerpo llega ya escapado.
     */
    static String marco(String titulo, String nombre, String cuerpo, String pie) {
        return """
                <!DOCTYPE html><html lang="es"><head><meta charset="UTF-8">\
                <meta name="viewport" content="width=device-width,initial-scale=1"><title>{titulo}</title></head>
                <body style="margin:0;padding:0;background:#eef1ea">
                <div style="display:none;max-height:0;overflow:hidden">{titulo}</div>
                <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#eef1ea;\
                padding:28px 12px;font-family:'Segoe UI',Arial,sans-serif;color:#142e2c;line-height:1.55"><tr><td align="center">
                <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:540px;\
                background:#ffffff;border-radius:12px;overflow:hidden;border:1px solid #dce2d8">
                <tr><td style="background:#165c4e;padding:22px 30px">
                <div style="color:#ffffff;font-size:20px;font-weight:bold;letter-spacing:.02em">Sección Crítica</div>
                <div style="color:#cfe3dc;font-size:13px">Portal de matrícula · UNI</div></td></tr>
                <tr><td style="padding:30px 30px 26px;font-size:15px">
                <h1 style="margin:0 0 18px;font-size:20px;color:#142e2c">{titulo}</h1>
                <p style="margin:0 0 16px">Hola, <b>{nombre}</b>:</p>
                {cuerpo}
                </td></tr>
                <tr><td style="padding:16px 30px;background:#f6f7f2;border-top:1px solid #dce2d8;font-size:12px;\
                color:#5b6b64">{pie}<br>Correo automático: no respondas a este mensaje.</td></tr>
                </table></td></tr></table></body></html>""".replace("{titulo}", e(titulo)).replace("{nombre}", e(nombre))
                .replace("{pie}", e(pie)).replace("{cuerpo}", cuerpo);
    }

    private static String primerNombre(String nombre) {
        var limpio = nombre == null ? "" : nombre.strip();
        int espacio = limpio.indexOf(' ');
        return espacio > 0 ? limpio.substring(0, espacio) : limpio;
    }

    private static String e(String texto) { return HtmlUtils.htmlEscape(texto, "UTF-8"); }
}
