package pe.uni.seccioncritica.service;

import static org.junit.jupiter.api.Assertions.*;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import pe.uni.seccioncritica.exception.EstudianteNoHabilitadoException;
import pe.uni.seccioncritica.exception.ServicioExternoNoDisponibleException;

/**
 * Strangler Fig de la verificación académica: el cliente HTTP real contra un servidor HTTP de verdad (levantado
 * en la prueba) y la fachada de enrutamiento en sus tres fases.
 */
class StranglerFigVerificacionTest {
    private HttpServer servidor;
    private final AtomicInteger llamadas = new AtomicInteger();
    private String url;

    /** Sistema académico simulado: 1 habilitado, 2 no habilitado, 3 error 500. */
    @BeforeEach
    void levantarSistemaAcademico() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/estudiantes/", intercambio -> {
            llamadas.incrementAndGet();
            var id = intercambio.getRequestURI().getPath().split("/")[2];
            int estado = 200;
            String cuerpo = switch (id) {
                case "1" -> "{\"habilitado\": true}";
                case "2" -> "{\"habilitado\": false, \"motivo\": \"Tienes una deuda pendiente con tesorería.\"}";
                default -> { estado = 500; yield "{}"; }
            };
            var bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().add("Content-Type", "application/json");
            intercambio.sendResponseHeaders(estado, bytes.length);
            try (var salida = intercambio.getResponseBody()) { salida.write(bytes); }
        });
        servidor.start();
        url = "http://127.0.0.1:" + servidor.getAddress().getPort();
    }

    @AfterEach
    void detener() { servidor.stop(0); }

    @Test
    void elClienteRealInterpretaLaRespuestaDelSistemaAcademico() {
        var real = new VerificadorAcademicoHttp(url, Duration.ofSeconds(1));
        assertDoesNotThrow(() -> real.verificar(1));
        var rechazo = assertThrows(EstudianteNoHabilitadoException.class, () -> real.verificar(2));
        assertEquals("Tienes una deuda pendiente con tesorería.", rechazo.getMessage());
        assertThrows(RuntimeException.class, () -> real.verificar(3));
        assertFalse(new VerificadorAcademicoHttp("", Duration.ofSeconds(1)).configurado());
    }

    @Test
    void unNoHabilitadoNoSeReintentaNiAbreElCircuito() {
        var real = new VerificadorAcademicoHttp(url, Duration.ofSeconds(1));
        var servicio = new VerificacionAcademicaService(real, Duration.ofSeconds(2));
        for (int i = 0; i < 5; i++)
            assertThrows(EstudianteNoHabilitadoException.class, () -> servicio.verificar(2));
        assertEquals(5, llamadas.get(), "una llamada por intento: sin reintentos");
        assertDoesNotThrow(() -> servicio.verificar(1), "el circuito sigue cerrado");

        // Una caída real sí se reintenta y termina en un rechazo controlado.
        llamadas.set(0);
        assertThrows(ServicioExternoNoDisponibleException.class, () -> servicio.verificar(3));
        assertEquals(3, llamadas.get(), "tres intentos");
        servicio.cerrar();
    }

    @Test
    void laFachadaEnrutaSegunLaFase() {
        var alActual = new ArrayList<Long>();
        var alNuevo = new ArrayList<Long>();
        VerificadorAcademico actual = alActual::add;
        VerificadorAcademico nuevo = alNuevo::add;

        var t1 = new VerificadorEnrutado(actual, nuevo, 0);
        var t2 = new VerificadorEnrutado(actual, nuevo, 30);
        var t3 = new VerificadorEnrutado(actual, nuevo, 100);
        assertEquals(List.of("T1", "T2", "T3"), List.of(t1.fase(), t2.fase(), t3.fase()));

        for (long id = 0; id < 100; id++) t2.verificar(id);
        assertEquals(30, alNuevo.size(), "30 % de los estudiantes al nuevo");
        assertEquals(70, alActual.size());
        assertTrue(t2.vaAlNuevo(129) && !t2.vaAlNuevo(130), "el reparto es estable por estudiante");
        for (long id = 0; id < 10; id++) assertFalse(t1.vaAlNuevo(id));
        for (long id = 0; id < 10; id++) assertTrue(t3.vaAlNuevo(id));
        assertThrows(IllegalArgumentException.class, () -> new VerificadorEnrutado(actual, nuevo, 101));
    }

    @Test
    void enFaseT2ElServidorRealRecibeSoloSuParte() {
        var demo = new VerificadorAcademicoDemo("ok", Duration.ZERO);
        var enrutado = new VerificadorEnrutado(demo, new VerificadorAcademicoHttp(url, Duration.ofSeconds(1)), 50);
        enrutado.verificar(1);      // 1 % 100 < 50 → al real, que lo habilita
        enrutado.verificar(77);     // 77 % 100 ≥ 50 → al simulado
        assertEquals(1, llamadas.get());
        assertThrows(EstudianteNoHabilitadoException.class, () -> enrutado.verificar(2));
        var sinUrl = new VerificadorAcademicoHttp("", Duration.ofSeconds(1));
        assertThrows(IllegalStateException.class, () -> new VerificadorEnrutado(demo, sinUrl, 10),
                "no se puede pasar a T2 sin URL del sistema real");
        assertThrows(IllegalStateException.class, () -> new VerificadorEnrutado(demo, sinUrl, 1), "ni con el 1 %");
        assertDoesNotThrow(() -> new VerificadorEnrutado(demo, sinUrl, 0), "en T1 la URL no hace falta");
    }
}
