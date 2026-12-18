package pe.uni.seccioncritica.service;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZonedDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import pe.uni.seccioncritica.controller.PaginasTestApoyo;
import pe.uni.seccioncritica.model.Aviso;
import pe.uni.seccioncritica.model.Movimiento;

/** Página de inicio con fechas fijas: no depende del día en que se ejecuten las pruebas. */
@SpringBootTest
@AutoConfigureMockMvc
class InicioServiceTest {
    /** Viernes 27 de noviembre de 2026, con la matrícula abierta (16 nov – 11 dic). */
    static final ZonedDateTime VIERNES_11 = ZonedDateTime.of(2026, 11, 27, 11, 0, 0, 0, Movimiento.ZONA);

    @Autowired InicioService inicios;
    @Autowired MatriculaService matricula;
    @Autowired JdbcTemplate db;
    @Autowired MockMvc mvc;

    @BeforeEach
    void reiniciar() {
        db.update("DELETE FROM calendario");
        db.update("DELETE FROM matricula");
        db.update("DELETE FROM lista_espera");
        db.update("DELETE FROM historial");
        db.update("UPDATE seccion SET cupo_disponible = cupo_maximo");
    }

    @AfterEach
    void limpiarCalendario() { db.update("DELETE FROM calendario"); }

    @Test
    void sinMatriculasAvisaQueFaltaMatricularse() {
        var inicio = inicios.inicio(1, VIERNES_11);
        assertEquals("Viernes 27 de noviembre", inicio.fechaHoy());
        assertEquals("Matrícula abierta", inicio.estadoMatricula());
        assertTrue(inicio.clasesHoy().isEmpty());
        assertNull(inicio.proximaClase());
        assertEquals("Aún no te has matriculado", inicio.avisos().get(0).titulo());
        assertTrue(inicio.avisos().get(0).texto().contains("11 de diciembre (en 14 días)"));
    }

    @Test
    void muestraLasClasesDeHoyYLaProxima() {
        matricula.matricular(1, 4);   // Construcción de software: teoría miércoles 14–16, práctica viernes 10–12
        var inicio = inicios.inicio(1, VIERNES_11);
        assertEquals(1, inicio.clasesHoy().size(), "la práctica del viernes");
        assertEquals("Construcción de software", inicio.proximaClase().curso());
        assertEquals("Miércoles", inicio.cuandoProxima());
        assertTrue(inicio.avisos().stream().map(Aviso::titulo).anyMatch(t -> t.equals("Te quedan 7 créditos")));

        var martesNoche = ZonedDateTime.of(2026, 12, 1, 20, 0, 0, 0, Movimiento.ZONA);
        assertEquals("Mañana", inicios.inicio(1, martesNoche).cuandoProxima());
        var miercolesTemprano = martesNoche.plusHours(12);
        assertEquals("Hoy", inicios.inicio(1, miercolesTemprano).cuandoProxima());
    }

    @Test
    void avisaLaListaDeEsperaYLaVacanteObtenida() {
        matricula.matricular(1, 4);
        matricula.unirseEspera(3, 4);
        var titulos = inicios.inicio(3, ZonedDateTime.now(Movimiento.ZONA)).avisos().stream().map(Aviso::titulo).toList();
        assertTrue(titulos.contains("En lista de espera: Construcción de software"), titulos.toString());

        matricula.retirar(1, 4);
        titulos = inicios.inicio(3, ZonedDateTime.now(Movimiento.ZONA)).avisos().stream().map(Aviso::titulo).toList();
        assertTrue(titulos.contains("Obtuviste vacante en Construcción de software"), titulos.toString());
    }

    @Test
    void fueraDelPeriodoDeMatriculaNoAvisaSobreCreditos() {
        // Sin configuración guardada la demo deja la matrícula abierta; aquí rige el calendario.
        db.update("""
                INSERT INTO calendario (id, modo, matricula_inicio, matricula_fin, retiro_limite, clases_inicio)
                VALUES (1, 'SEGUN_CALENDARIO', DATE '2026-11-16', DATE '2026-12-11', DATE '2026-12-18', DATE '2027-01-11')""");
        var enero = ZonedDateTime.of(2027, 1, 20, 9, 0, 0, 0, Movimiento.ZONA);
        var inicio = inicios.inicio(1, enero);
        assertEquals("Matrícula cerrada", inicio.estadoMatricula());
        assertTrue(inicio.avisos().isEmpty());
        assertTrue(inicio.calendario().get(0).pasada());
    }

    @Test
    void laMatriculaAbreYCierraAlMinutoIndicado() {
        // Abre el sábado 19 de diciembre a las 10:00 y cierra el lunes 21 a las 18:30.
        db.update("""
                INSERT INTO calendario (id, modo, matricula_inicio, matricula_fin, retiro_limite, clases_inicio,
                                        hora_apertura, hora_cierre)
                VALUES (1, 'SEGUN_CALENDARIO', DATE '2026-12-19', DATE '2026-12-21', DATE '2026-12-28', DATE '2027-01-11',
                        TIME '10:00:00', TIME '18:30:00')""");
        var antes = inicios.inicio(1, ZonedDateTime.of(2026, 12, 19, 9, 59, 0, 0, Movimiento.ZONA));
        assertEquals("Matrícula próxima", antes.estadoMatricula());
        assertEquals("La matrícula abre el sábado 19 de diciembre a las 10:00", antes.avisos().get(0).titulo());
        assertEquals("Inicio de matrícula · 10:00", antes.calendario().get(0).nombre());

        var abierta = inicios.inicio(1, ZonedDateTime.of(2026, 12, 19, 10, 0, 0, 0, Movimiento.ZONA));
        assertEquals("Matrícula abierta", abierta.estadoMatricula());
        assertTrue(abierta.avisos().get(0).texto().contains("21 de diciembre a las 18:30 (en 2 días)"),
                abierta.avisos().get(0).texto());

        var ultimoMinuto = inicios.inicio(1, ZonedDateTime.of(2026, 12, 21, 18, 30, 30, 0, Movimiento.ZONA));
        assertEquals("Matrícula abierta", ultimoMinuto.estadoMatricula());
        var cerrada = inicios.inicio(1, ZonedDateTime.of(2026, 12, 21, 18, 31, 0, 0, Movimiento.ZONA));
        assertEquals("Matrícula cerrada", cerrada.estadoMatricula());
        assertTrue(cerrada.avisos().isEmpty());
    }

    @Test
    void laPaginaDeInicioYElPerfilSeRenderizan() throws Exception {
        mvc.perform(get("/inicio").with(PaginasTestApoyo.sesion(1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Hola, Ana")))
                .andExpect(content().string(containsString("Ingeniería de Software")))
                .andExpect(content().string(containsString("Calendario 2026-II")));
        mvc.perform(get("/cuenta").with(PaginasTestApoyo.sesion(1)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Datos académicos")))
                .andExpect(content().string(containsString("5.° ciclo")));
    }
}
