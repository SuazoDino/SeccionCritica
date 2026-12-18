package pe.uni.seccioncritica.service;

import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;

/**
 * Métricas de negocio publicadas en /actuator/metrics (solo para el administrador). Se registran en el registro
 * global de Micrometer, que Spring Boot conecta al de la aplicación; en pruebas sin Spring no hacen nada.
 * Complementan las automáticas de Spring Boot: http.server.requests (latencia por URL), hikaricp.* (pool de
 * conexiones), jvm.* y process.*. Los inicios de sesión fallidos (seccioncritica.login.fallido) los cuenta
 * {@code ControlIntentos}, en la capa de seguridad.
 */
public final class Metricas {
    private Metricas() { }

    /** Duración y cantidad de matrículas pedidas por los alumnos, por resultado y regla que la rechazó. */
    public static Timer matricula(String resultado, String motivo) {
        return Timer.builder("seccioncritica.matricula")
                .description("Solicitudes de matrícula de los alumnos")
                .tag("resultado", resultado).tag("motivo", motivo)
                .publishPercentileHistogram(false)
                .register(Metrics.globalRegistry);
    }

    /** Correos enviados o fallidos (activación y recuperación). */
    public static void correo(String resultado) {
        Metrics.counter("seccioncritica.correo", "resultado", resultado).increment();
    }
}
