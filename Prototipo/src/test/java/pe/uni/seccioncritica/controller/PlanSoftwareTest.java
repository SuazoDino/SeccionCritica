package pe.uni.seccioncritica.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;

import java.util.Set;
import java.util.TreeSet;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import pe.uni.seccioncritica.exception.CreditosExcedidosException;
import pe.uni.seccioncritica.exception.CruceDeHorarioException;
import pe.uni.seccioncritica.model.EstadoSeccion;
import pe.uni.seccioncritica.service.MatriculaService;

/**
 * El catálogo de producción (data-plan-software.sql) sobre una base propia: plan de Ingeniería de Software y
 * oferta para alumnos que pasan a 8.º ciclo, con 24 créditos como máximo.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:plan;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=5000",
        "spring.sql.init.data-locations=classpath:data-plan-software.sql",
        "seccioncritica.alumnos.max-creditos=24",
        "seccioncritica.alumnos.ciclo=8"})
@AutoConfigureMockMvc
class PlanSoftwareTest {
    static final Set<String> OBLIGATORIOS = Set.of("SW803", "SW805", "SW809", "SW807", "GS804", "HU801");
    static final Set<String> ELECTIVOS = Set.of("SI807", "SI902", "FB402", "SW112", "SW113", "SW115", "SW119", "SW120",
            "SW121", "SW122", "SW126", "SW129", "SW130");

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired MatriculaService matricula;

    @BeforeEach
    void limpiar() {
        db.update("DELETE FROM matricula");
        db.update("DELETE FROM lista_espera");
        db.update("DELETE FROM historial");
        db.update("DELETE FROM recuperacion");
        db.update("DELETE FROM aprobado");
        db.update("DELETE FROM cuenta");
        db.update("DELETE FROM estudiante");
        db.update("UPDATE seccion SET cupo_disponible = cupo_maximo");
    }

    private long registrar(String codigo, String correo) throws Exception {
        mvc.perform(post("/admin/alumnos").with(FuncionesTest.ADMIN).with(csrf())
                        .param("codigo", codigo).param("nombre", "Alumno " + codigo).param("correo", correo)
                        .param("maxCreditos", "24").param("carrera", "Ingeniería de Software").param("ciclo", "8"))
                .andExpect(flash().attribute("exito", Matchers.containsString("Alumno registrado")));
        return db.queryForObject("SELECT id FROM estudiante WHERE codigo = ?", Long.class, codigo);
    }

    private long seccion(String curso, String nombre) {
        return db.queryForObject("SELECT s.id FROM seccion s JOIN curso c ON c.id = s.curso_id WHERE c.codigo = ? AND s.nombre = ?",
                Long.class, curso, nombre);
    }

    @Test
    void elPlanTieneSusDiezCiclosYLosElectivos() {
        assertEquals(63, db.queryForObject("SELECT COUNT(*) FROM curso WHERE ciclo IS NOT NULL", Integer.class));
        assertEquals(25, db.queryForObject("SELECT COUNT(*) FROM curso WHERE electivo", Integer.class));
        assertEquals(18, db.queryForObject("SELECT SUM(creditos) FROM curso WHERE ciclo = 8", Integer.class),
                "el 8.º ciclo suma 18 créditos, como en el plan");
    }

    @Test
    void unAlumnoDeOctavoVeLosCursosDeSuCicloYLosElectivosHabilitados() throws Exception {
        mvc.perform(get("/admin/alumnos").with(FuncionesTest.ADMIN))
                .andExpect(content().string(Matchers.containsString("name=\"maxCreditos\" type=\"number\" min=\"1\" max=\"30\" value=\"24\"")))
                .andExpect(content().string(Matchers.containsString("name=\"ciclo\" type=\"number\" min=\"1\" max=\"12\" value=\"8\"")));
        long id = registrar("20220001A", "dino.suazo.z@uni.pe");
        assertEquals(46, db.queryForObject("SELECT COUNT(*) FROM aprobado WHERE estudiante_id = ?", Integer.class, id),
                "como alumno regular se le dan por aprobados los obligatorios de los ciclos 1 a 7");

        var oferta = new TreeSet<String>();
        matricula.oferta(id).forEach(c -> oferta.add(c.curso().codigo()));
        var esperado = new TreeSet<String>(OBLIGATORIOS);
        esperado.addAll(ELECTIVOS);
        assertEquals(esperado, oferta);
        assertTrue(matricula.noHabilitados(id).isEmpty(), "todo lo que se ofrece ya lo puede llevar");
        matricula.oferta(id).forEach(c -> c.secciones().forEach(s ->
                assertEquals(EstadoSeccion.DISPONIBLE, s.estado(), c.curso().codigo() + " " + s.seccion().nombre())));
    }

    @Test
    void puedeLlevarTodoSuCicloEnCualquierTurnoYCompletar24ConElectivos() throws Exception {
        long manana = registrar("20220001A", "a.uno@uni.pe");
        long tarde = registrar("20220002B", "b.dos@uni.pe");
        for (var curso : OBLIGATORIOS) {
            matricula.matricular(manana, seccion(curso, "A"));
            matricula.matricular(tarde, seccion(curso, "B"));
        }
        assertEquals(18, matricula.creditos(manana));
        assertEquals(18, matricula.creditos(tarde));

        matricula.matricular(manana, seccion("FB402", "A"));
        matricula.matricular(manana, seccion("SW119", "A"));
        assertEquals(24, matricula.creditos(manana));
        assertThrows(CreditosExcedidosException.class, () -> matricula.matricular(manana, seccion("SI807", "A")));
    }

    @Test
    void soloElCruceEntrePracticasBloquea() throws Exception {
        long id = registrar("20220001A", "a.uno@uni.pe");
        matricula.matricular(id, seccion("SI807", "A"));     // práctica miércoles 19–21
        // Computación Gráfica también tiene práctica el miércoles 19–21: cruce entre prácticas.
        assertThrows(CruceDeHorarioException.class, () -> matricula.matricular(id, seccion("SW112", "A")));
        // Computación Paralela tiene teoría el lunes 19–21, igual que la teoría de SI807: se permite.
        matricula.matricular(id, seccion("SW115", "A"));
        // Taller de Desarrollo y Operaciones Continuas (práctica sábado 8–12) cruza con HU801 A, no con la B.
        matricula.matricular(id, seccion("SW130", "A"));
        assertThrows(CruceDeHorarioException.class, () -> matricula.matricular(id, seccion("HU801", "A")));
        matricula.matricular(id, seccion("HU801", "B"));
    }
}
