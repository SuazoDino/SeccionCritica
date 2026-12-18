package pe.uni.seccioncritica.seguridad;

import io.micrometer.core.instrument.Metrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;
import pe.uni.seccioncritica.repository.AdministradorRepository;
import pe.uni.seccioncritica.repository.CuentaRepository;

/**
 * Frena la adivinación de contraseñas: tras varios intentos fallidos seguidos la cuenta queda bloqueada
 * unos minutos. El contador vive en la base, así que funciona igual con varias instancias.
 */
@Component
public class ControlIntentos {
    private static final Logger log = LoggerFactory.getLogger(ControlIntentos.class);

    private final CuentaRepository cuentas;
    private final AdministradorRepository administradores;
    private final int intentosMaximos;
    private final int minutosBloqueo;

    public ControlIntentos(CuentaRepository cuentas, AdministradorRepository administradores,
                           @Value("${seccioncritica.acceso.intentos-maximos}") int intentosMaximos,
                           @Value("${seccioncritica.acceso.minutos-bloqueo}") int minutosBloqueo) {
        this.cuentas = cuentas;
        this.administradores = administradores;
        this.intentosMaximos = intentosMaximos;
        this.minutosBloqueo = minutosBloqueo;
    }

    @EventListener
    public void fallo(AuthenticationFailureBadCredentialsEvent evento) {
        var codigo = evento.getAuthentication().getName().strip();
        log.warn("evento=inicio_sesion_fallido codigo={}", codigo);
        Metrics.counter("seccioncritica.login.fallido").increment();
        // Solo una de las dos tablas tiene ese usuario; en la otra la sentencia no modifica nada.
        cuentas.registrarFallo(codigo, intentosMaximos, minutosBloqueo);
        administradores.registrarFallo(codigo, intentosMaximos, minutosBloqueo);
    }

    @EventListener
    public void exito(AuthenticationSuccessEvent evento) {
        var usuario = evento.getAuthentication().getName();
        cuentas.registrarAccesoCorrecto(usuario);
        administradores.registrarAccesoCorrecto(usuario);
    }
}
