package pe.uni.seccioncritica.service;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import pe.uni.seccioncritica.exception.EstudianteNoHabilitadoException;

/**
 * Cliente del sistema académico real (Strangler Fig, lo nuevo). Contrato:
 * {@code GET {url}/estudiantes/{id}/habilitacion} → {@code {"habilitado": true|false, "motivo": "..."}}.
 * <ul>
 *   <li>{@code habilitado=false}: rechazo académico ({@link EstudianteNoHabilitadoException}); no se reintenta.</li>
 *   <li>Error HTTP, red o respuesta vacía: falla del servicio; la manejan el reintento y el circuit breaker.</li>
 * </ul>
 */
@Component
class VerificadorAcademicoHttp implements VerificadorAcademico {
    /** Respuesta del sistema académico. */
    record Respuesta(boolean habilitado, String motivo) {
    }

    private final RestClient cliente;
    private final boolean configurado;

    VerificadorAcademicoHttp(@Value("${verificacion.http.url:}") String url,
                             @Value("${verificacion.http.timeout-conexion:1s}") Duration timeoutConexion) {
        this.configurado = !url.isBlank();
        var http = HttpClient.newBuilder().connectTimeout(timeoutConexion).build();
        this.cliente = RestClient.builder()
                .baseUrl(configurado ? url : "http://sin-configurar.invalid")
                .requestFactory(new JdkClientHttpRequestFactory(http))
                .build();
    }

    boolean configurado() { return configurado; }

    @Override
    public void verificar(long estudianteId) {
        if (!configurado) throw new IllegalStateException("verificacion.http.url no está configurada");
        var respuesta = cliente.get().uri("/estudiantes/{id}/habilitacion", estudianteId)
                .retrieve().body(Respuesta.class);
        if (respuesta == null) throw new IllegalStateException("El sistema académico respondió vacío");
        if (!respuesta.habilitado()) throw new EstudianteNoHabilitadoException(respuesta.motivo());
    }
}
