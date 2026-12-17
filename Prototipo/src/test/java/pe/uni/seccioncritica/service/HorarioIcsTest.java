package pe.uni.seccioncritica.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Formato iCalendar: escape de texto, plegado de líneas largas y primer día de cada clase. */
class HorarioIcsTest {
    @Test
    void escapaLosCaracteresEspeciales() {
        assertEquals("a\\, b\\; c\\\\d\\ne", HorarioIcs.texto("a, b; c\\d\ne"));
    }

    @Test
    void pliegaLasLineasA75OctetosSinPartirUnCaracter() {
        var ics = new StringBuilder();
        HorarioIcs.linea(ics, "SUMMARY:" + "á".repeat(60));
        for (var linea : ics.toString().split("\r\n"))
            assertTrue(linea.getBytes(StandardCharsets.UTF_8).length <= 75, linea);
        assertEquals("SUMMARY:" + "á".repeat(60), ics.toString().replace("\r\n ", "").strip());
    }

    @Test
    void cadaClaseEmpiezaElPrimerDiaQueLeTocaDesdeElInicio() {
        var lunes = LocalDate.of(2027, 1, 11);
        assertEquals(lunes, HorarioIcs.primerDia(lunes, 1));
        assertEquals(LocalDate.of(2027, 1, 17), HorarioIcs.primerDia(lunes, 7));
        assertEquals(LocalDate.of(2027, 1, 13), HorarioIcs.primerDia(LocalDate.of(2027, 1, 13), 3));
    }
}
