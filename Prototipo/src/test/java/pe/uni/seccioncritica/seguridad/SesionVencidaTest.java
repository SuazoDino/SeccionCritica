package pe.uni.seccioncritica.seguridad;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SesionVencidaTest {
    @Test
    void conservaTokenSeguroConContexto() throws Exception {
        var request = new MockHttpServletRequest("GET", "/app/restablecer");
        request.setContextPath("/app");
        request.setQueryString("token=abc_123-xyz");
        var response = new MockHttpServletResponse();
        new SesionVencida().onInvalidSessionDetected(request, response);
        assertEquals("/app/restablecer?token=abc_123-xyz", response.getRedirectedUrl());
    }

    @Test
    void descartaConsultaConSaltoDeLinea() throws Exception {
        var request = new MockHttpServletRequest("GET", "/restablecer");
        request.setQueryString("token=abc\r\nLocation: https://ejemplo.invalid");
        var response = new MockHttpServletResponse();
        new SesionVencida().onInvalidSessionDetected(request, response);
        assertEquals("/restablecer", response.getRedirectedUrl());
    }

    @Test
    void noRedirigeAUnaRutaExterna() throws Exception {
        var request = new MockHttpServletRequest("GET", "//ejemplo.invalid/login");
        var response = new MockHttpServletResponse();
        new SesionVencida().onInvalidSessionDetected(request, response);
        assertEquals("/login?expirada", response.getRedirectedUrl());
    }
}
