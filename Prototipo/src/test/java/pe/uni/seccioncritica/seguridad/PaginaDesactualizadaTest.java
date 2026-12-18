package pe.uni.seccioncritica.seguridad;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockHttpServletRequest;

/** A dónde vuelve un formulario con token viejo: solo a páginas del portal escritas en el código. */
class PaginaDesactualizadaTest {

    private static String origen(String referer) {
        var request = new MockHttpServletRequest("POST", "/matricular");
        request.setServerName("localhost");
        if (!referer.equals("(ninguno)")) request.addHeader("Referer", referer);
        return PaginaDesactualizada.origen(request);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "http://localhost/inicio, /inicio",
            "http://localhost/oferta?x=1, /oferta",
            "http://localhost/matriculas, /matriculas",
            "http://localhost/avance, /avance",
            "http://localhost/historial, /historial",
            "http://localhost/cuenta, /cuenta",
            "http://localhost/admin, /admin",
            "http://localhost/admin/oferta, /admin/oferta",
            "http://localhost/admin/alumnos, /admin/alumnos",
            "http://localhost/admin/calendario, /admin/calendario",
            "http://localhost/admin/bitacora, /admin/bitacora",
            "http://localhost/admin/secciones/101, /admin/secciones/101",
            "http://localhost/admin/alumnos/7, /admin/alumnos/7",
            "http://localhost/admin/cursos/0042, /admin/cursos/42",
            "http://localhost/admin/cursos/abc, /",
            "http://localhost/admin/secciones/1234567890123, /",
            "http://localhost/otra, /",
            "http://localhost, /",
            "https://otro.example/oferta, /",
            "http://localhost//otro.example/oferta, /",
            "mailto:alguien, /",
            "http://localhost/%zz, /",
            "(ninguno), /"})
    void vuelveSoloAPaginasConocidas(String referer, String destino) {
        assertEquals(destino, origen(referer));
    }
}
