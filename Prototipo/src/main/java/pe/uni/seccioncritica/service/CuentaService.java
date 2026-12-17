package pe.uni.seccioncritica.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.ClaveInvalidaException;
import pe.uni.seccioncritica.exception.EnlaceInvalidoException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.Cuenta;
import pe.uni.seccioncritica.repository.CuentaRepository;

/** Activación, recuperación y cambio de contraseña. Los enlaces son de un solo uso. */
@Service
public class CuentaService {
    /** Recuperación: la pide el propio estudiante, que está esperando el correo. */
    public static final Duration VIGENCIA_ENLACE = Duration.ofMinutes(30);
    /** Activación: la envía la coordinación y el alumno puede tardar en revisar su correo. */
    public static final Duration VIGENCIA_ACTIVACION = Duration.ofHours(72);
    private static final SecureRandom AZAR = new SecureRandom();

    private final CuentaRepository cuentas;
    private final PasswordEncoder codificador;
    private final Notificador notificador;
    private final String urlPublica;

    public CuentaService(CuentaRepository cuentas, PasswordEncoder codificador, Notificador notificador,
                         @Value("${seccioncritica.url-publica}") String urlPublica) {
        this.cuentas = cuentas;
        this.codificador = codificador;
        this.notificador = notificador;
        this.urlPublica = urlPublica;
    }

    /**
     * Envía un enlace nuevo y anula los anteriores. Devuelve el enlace solo si la cuenta existe;
     * quien llama debe responder lo mismo en ambos casos para no revelar qué códigos están registrados.
     */
    @Transactional
    public Optional<String> solicitarRecuperacion(String codigo) {
        return cuentas.buscarPorCodigo(codigo.strip()).map(cuenta -> {
            var token = nuevoToken();
            cuentas.anularRecuperaciones(cuenta.estudianteId());
            cuentas.registrarRecuperacion(hash(token), cuenta.estudianteId(),
                    ahora().plus(cuenta.activa() ? VIGENCIA_ENLACE : VIGENCIA_ACTIVACION));
            var enlace = urlPublica + "/restablecer?token=" + token;
            notificador.enviarRecuperacion(cuenta, enlace);
            return enlace;
        });
    }

    public boolean enlaceVigente(String token) {
        return token != null && !token.isBlank() && cuentas.recuperacionVigente(hash(token), ahora());
    }

    /** Valida la contraseña antes de consumir el enlace: si no cumple, el estudiante puede corregirla. */
    @Transactional
    public void restablecer(String token, String clave, String confirmacion) {
        validar(clave, confirmacion);
        if (token == null || token.isBlank()) throw new EnlaceInvalidoException();
        long estudianteId = cuentas.consumirRecuperacion(hash(token), ahora()).orElseThrow(EnlaceInvalidoException::new);
        var cuenta = cuenta(estudianteId);
        cuentas.cambiarClave(estudianteId, codificador.encode(clave));
        cuentas.anularRecuperaciones(estudianteId);
        if (cuenta.activa()) notificador.avisarCambioDeClave(cuenta);
    }

    public Cuenta cuenta(long estudianteId) {
        return cuentas.buscar(estudianteId).orElseThrow(() -> new RecursoNoEncontradoException("la cuenta", estudianteId));
    }

    /** Cambio con la sesión iniciada: exige la contraseña actual para que una sesión abierta ajena no baste. */
    @Transactional
    public void cambiarClave(long estudianteId, String actual, String clave, String confirmacion) {
        var cuenta = cuenta(estudianteId);
        if (actual == null || !cuenta.activa() || !codificador.matches(actual, cuenta.claveHash()))
            throw new ClaveInvalidaException("La contraseña actual no es correcta.");
        validar(clave, confirmacion);
        if (clave.equals(actual))
            throw new ClaveInvalidaException("La contraseña nueva debe ser distinta de la actual.");
        cuentas.cambiarClave(estudianteId, codificador.encode(clave));
        cuentas.anularRecuperaciones(estudianteId);
        notificador.avisarCambioDeClave(cuenta);
    }

    /** Requisito de la contraseña nueva y el mensaje que se muestra si no se cumple. */
    private record ReglaClave(Predicate<String> incumple, String mensaje) {
    }

    /**
     * Requisitos en el orden en que se informan. Tabla en lugar de una cadena de if: agregar un requisito
     * es agregar una fila, sin aumentar la complejidad de {@link #validar}.
     */
    private static final List<ReglaClave> REGLAS_CLAVE = List.of(
            new ReglaClave(c -> c.length() < 8, "La contraseña debe tener al menos 8 caracteres."),
            // BCrypt ignora lo que pasa de 72 bytes; se rechaza para que la contraseña completa cuente.
            new ReglaClave(c -> c.getBytes(StandardCharsets.UTF_8).length > 72,
                    "La contraseña es demasiado larga (máximo 72 caracteres)."),
            new ReglaClave(c -> c.chars().noneMatch(Character::isLetter), "La contraseña debe combinar letras y números."),
            new ReglaClave(c -> c.chars().noneMatch(Character::isDigit), "La contraseña debe combinar letras y números."));

    private static void validar(String clave, String confirmacion) {
        var texto = clave == null ? "" : clave;
        for (var regla : REGLAS_CLAVE)
            if (regla.incumple().test(texto)) throw new ClaveInvalidaException(regla.mensaje());
        if (!texto.equals(confirmacion)) throw new ClaveInvalidaException("Las contraseñas no coinciden.");
    }

    private static String nuevoToken() {
        var bytes = new byte[32];
        AZAR.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no disponible", e);
        }
    }

    private static OffsetDateTime ahora() { return OffsetDateTime.now(ZoneOffset.UTC); }
}
