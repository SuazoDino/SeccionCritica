package pe.uni.seccioncritica.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Cambio de sección, cursos no habilitados, avance curricular y horario .ics, de punta a punta por HTTP. */
@SpringBootTest
@AutoConfigureMockMvc
class EstudianteFuncionesTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    @BeforeEach
    @AfterEach
    void reiniciar() {
        db.update("DELETE FROM matricula");
        db.update("DELETE FROM lista_espera");
        db.update("DELETE FROM historial");
        db.update("DELETE FROM calendario");
        db.update("UPDATE seccion SET cupo_disponible = cupo_maximo");
    }

    private void matricular(long estudiante, long seccion) throws Exception {
        mvc.perform(post("/matricular").with(PaginasTest.sesion(estudiante)).with(csrf()).param("seccion", String.valueOf(seccion)))
                .andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
    }

    @Test
    void cambiarDeSeccionDesdeLaOferta() throws Exception {
        matricular(2, 1);
        mvc.perform(get("/oferta").with(PaginasTest.sesion(2)))
                .andExpect(content().string(containsString("Cambiarme a esta sección")))
                .andExpect(content().string(containsString("name=\"desde\" value=\"1\"")));
        mvc.perform(post("/cambiar").with(PaginasTest.sesion(2)).with(csrf()).param("desde", "1").param("hacia", "6"))
                .andExpect(redirectedUrl("/oferta"))
                .andExpect(flash().attribute("exito", containsString("Cambio de sección confirmado")));
        assertEquals(6L, db.queryForObject("SELECT seccion_id FROM matricula WHERE estudiante_id = 2", Long.class));
        mvc.perform(get("/historial").with(PaginasTest.sesion(2)))
                .andExpect(content().string(containsString("Cambio de sección")))
                .andExpect(content().string(containsString("Desde la sección A")));
        // Un cambio rechazado vuelve a la oferta con el motivo y no toca nada.
        mvc.perform(post("/cambiar").with(PaginasTest.sesion(2)).with(csrf()).param("desde", "1").param("hacia", "6"))
                .andExpect(flash().attribute("error", containsString("Ya no estás matriculado")));
    }

    @Test
    void laOfertaExplicaLosCursosQueAunNoPuedeLlevar() throws Exception {
        // Luis no aprobó Programación I: Estructuras de datos se le muestra con el motivo.
        mvc.perform(get("/oferta").with(PaginasTest.sesion(2)))
                .andExpect(content().string(containsString("Aún no puedes llevar")))
                .andExpect(content().string(containsString("Requiere aprobar CC101 · Programación I")));
        // Ana sí lo aprobó: no aparece la sección.
        mvc.perform(get("/oferta").with(PaginasTest.sesion(1)))
                .andExpect(content().string(not(containsString("Aún no puedes llevar"))));
    }

    @Test
    void elAvanceSeparaAprobadosEnCursoYPendientes() throws Exception {
        matricular(1, 4);
        // Otras pruebas del mismo contexto pueden haber creado cursos: el total sale de la base, no de una constante.
        int cursos = db.queryForObject("SELECT COUNT(*) FROM curso WHERE activo", Integer.class);
        mvc.perform(get("/avance").with(PaginasTest.sesion(1))).andExpect(status().isOk())
                .andExpect(content().string(containsString("Mi avance")))
                .andExpect(content().string(containsString("1 de " + cursos)))
                .andExpect(content().string(containsString("4 créditos aprobados")))
                .andExpect(content().string(containsString("5 créditos en curso")))
                .andExpect(content().string(containsString("Ya puedes llevarlo")));
        mvc.perform(get("/avance").with(PaginasTest.sesion(2)))
                .andExpect(content().string(containsString("Aún no tienes cursos aprobados")))
                .andExpect(content().string(containsString("Requiere aprobar CC101")));
    }

    @Test
    void elHorarioSeExportaEnIcs() throws Exception {
        mvc.perform(get("/horario.ics").with(PaginasTest.sesion(1)))
                .andExpect(redirectedUrl("/matriculas"))
                .andExpect(flash().attribute("error", containsString("Aún no tienes cursos")));

        matricular(1, 4);   // Construcción de software: teoría miércoles 14–16, práctica viernes 10–12
        mvc.perform(get("/matriculas").with(PaginasTest.sesion(1)))
                .andExpect(content().string(containsString("Agregar a mi calendario (.ics)")));
        var respuesta = mvc.perform(get("/horario.ics").with(PaginasTest.sesion(1)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/calendar"))
                .andExpect(header().string("Content-Disposition", containsString(".ics")))
                .andReturn().getResponse();
        var ics = new String(respuesta.getContentAsByteArray(), StandardCharsets.UTF_8);
        assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\n"), ics);
        assertTrue(ics.endsWith("END:VCALENDAR\r\n"), ics);
        // Las clases empiezan el lunes 11 de enero de 2027: la teoría del miércoles cae el 13.
        assertTrue(ics.contains("DTSTART;TZID=America/Lima:20270113T140000\r\n"), ics);
        assertTrue(ics.contains("DTEND;TZID=America/Lima:20270113T160000\r\n"), ics);
        assertTrue(ics.contains("DTSTART;TZID=America/Lima:20270115T100000\r\n"), ics);
        assertTrue(ics.contains("RRULE:FREQ=WEEKLY;COUNT=16\r\n"), ics);
        assertEquals(2, ics.split("BEGIN:VEVENT").length - 1);
    }
}
