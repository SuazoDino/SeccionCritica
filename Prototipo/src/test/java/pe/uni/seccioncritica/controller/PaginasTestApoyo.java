package pe.uni.seccioncritica.controller;

import org.springframework.test.web.servlet.request.RequestPostProcessor;

/** Acceso público a la sesión de prueba de {@link PaginasTest} desde otros paquetes. */
public final class PaginasTestApoyo {
    private PaginasTestApoyo() { }

    public static RequestPostProcessor sesion(long estudianteId) { return PaginasTest.sesion(estudianteId); }
}
