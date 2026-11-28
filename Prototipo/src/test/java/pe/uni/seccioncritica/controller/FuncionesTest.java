package pe.uni.seccioncritica.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import pe.uni.seccioncritica.seguridad.AdministradorSesion;

/** Lista de espera, historial, constancia PDF y panel de administración, de punta a punta por HTTP. */
@SpringBootTest
@AutoConfigureMockMvc
class FuncionesTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    static final RequestPostProcessor ADMIN = user(new AdministradorSesion("admin", "Coordinación", "x", false));

    @BeforeEach
    void reiniciar() {
        db.update("DELETE FROM matricula");
        db.update("DELETE FROM lista_espera");
        db.update("DELETE FROM historial");
        db.update("UPDATE seccion SET cupo_disponible = cupo_maximo");
        db.update("UPDATE seccion SET cupo_maximo = 1, cupo_disponible = 1 WHERE id = 4");
        db.update("UPDATE administrador SET intentos_fallidos = 0, bloqueada_hasta = NULL");
    }

    @Test
    void listaDeEsperaDesdeLaOferta() throws Exception {
        matricular(1, 4);
        mvc.perform(post("/espera").with(PaginasTest.sesion(3)).with(csrf()).param("seccion", "4"))
                .andExpect(redirectedUrl("/oferta"))
                .andExpect(flash().attribute("exito", containsString("lista de espera")));
        mvc.perform(get("/oferta").with(PaginasTest.sesion(3)))
                .andExpect(content().string(containsString("En espera · puesto 1")));
        mvc.perform(get("/oferta").with(PaginasTest.sesion(2)))
                .andExpect(content().string(containsString("1 en espera")));

        mvc.perform(post("/retirar").with(PaginasTest.sesion(1)).with(csrf()).param("seccion", "4"));
        mvc.perform(get("/matriculas").with(PaginasTest.sesion(3)))
                .andExpect(content().string(containsString("Construcción de software")));
        mvc.perform(get("/historial").with(PaginasTest.sesion(3)))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Vacante asignada desde la lista de espera")))
                .andExpect(content().string(containsString("Ingreso a lista de espera")));

        mvc.perform(post("/espera/salir").with(PaginasTest.sesion(2)).with(csrf()).param("seccion", "4"))
                .andExpect(flash().attribute("error", containsString("No estabas en la lista de espera")));
    }

    @Test
    void historialVacioSeExplica() throws Exception {
        mvc.perform(get("/historial").with(PaginasTest.sesion(2)))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Aún no hay movimientos.")));
    }

    @Test
    void constanciaEnPdf() throws Exception {
        mvc.perform(get("/constancia").with(PaginasTest.sesion(2)))
                .andExpect(redirectedUrl("/matriculas"))
                .andExpect(flash().attribute("error", containsString("Aún no tienes matrículas")));
        mvc.perform(get("/matriculas").with(PaginasTest.sesion(2)))
                .andExpect(content().string(not(containsString("Descargar constancia"))));

        matricular(2, 1);
        mvc.perform(get("/matriculas").with(PaginasTest.sesion(2)))
                .andExpect(content().string(containsString("Descargar constancia")));
        var respuesta = mvc.perform(get("/constancia").with(PaginasTest.sesion(2)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/pdf"))
                .andExpect(header().string("Content-Disposition", containsString("constancia-matricula-codigo-2.pdf")))
                .andReturn().getResponse().getContentAsByteArray();
        assertTrue(new String(respuesta, 0, 5, StandardCharsets.US_ASCII).startsWith("%PDF-"));
        assertTrue(respuesta.length > 1000);
    }

    @Test
    void cadaRolSoloVeSuPortal() throws Exception {
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave").user("admin").password("Matricula2026"))
                .andExpect(redirectedUrl("/admin"));
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave").user("20230001A").password("Matricula2026"))
                .andExpect(redirectedUrl("/inicio"));
        mvc.perform(get("/").with(ADMIN)).andExpect(redirectedUrl("/admin"));
        mvc.perform(get("/admin").with(PaginasTest.sesion(1))).andExpect(status().isForbidden());
        mvc.perform(get("/oferta").with(ADMIN)).andExpect(status().isForbidden());
        mvc.perform(get("/admin")).andExpect(redirectedUrl("/login"));
    }

    @Test
    void panelDeOcupacionYDetalle() throws Exception {
        matricular(1, 4);
        mvc.perform(post("/espera").with(PaginasTest.sesion(3)).with(csrf()).param("seccion", "4"));
        mvc.perform(get("/admin").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Así va la matrícula.")))
                .andExpect(content().string(containsString("Construcción de software")))
                .andExpect(content().string(containsString("Llena")));
        mvc.perform(get("/admin/secciones/4").with(ADMIN))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Ana Torres")))
                .andExpect(content().string(containsString("María Flores")));
        mvc.perform(get("/admin/secciones/999").with(ADMIN)).andExpect(status().isNotFound());
    }

    @Test
    void aumentarElCupoAtiendeLaListaDeEspera() throws Exception {
        matricular(1, 4);
        mvc.perform(post("/espera").with(PaginasTest.sesion(3)).with(csrf()).param("seccion", "4"));
        mvc.perform(post("/admin/secciones/4/cupo").with(ADMIN).with(csrf()).param("cupo", "0"))
                .andExpect(flash().attribute("error", containsString("entre 1 y 500")));
        mvc.perform(post("/admin/secciones/4/cupo").with(ADMIN).with(csrf()).param("cupo", "3"))
                .andExpect(redirectedUrl("/admin/secciones/4"))
                .andExpect(flash().attribute("exito", containsString("1 estudiante recibió su vacante")));
        assertEquals(1, cupos(4));
        mvc.perform(post("/admin/secciones/4/cupo").with(ADMIN).with(csrf()).param("cupo", "1"))
                .andExpect(flash().attribute("error", containsString("ya tiene 2 matriculados")));
    }

    @Test
    void crearCursoYSeccionLosPublicaEnLaOferta() throws Exception {
        db.update("DELETE FROM sesion WHERE seccion_id IN (SELECT s.id FROM seccion s JOIN curso c ON c.id = s.curso_id WHERE c.codigo = 'IA401')");
        db.update("DELETE FROM seccion WHERE curso_id IN (SELECT id FROM curso WHERE codigo = 'IA401')");
        db.update("DELETE FROM curso WHERE codigo = 'IA401'");

        mvc.perform(post("/admin/cursos").with(ADMIN).with(csrf())
                        .param("codigo", "IA 401").param("nombre", "Inteligencia artificial").param("creditos", "3"))
                .andExpect(flash().attribute("error", containsString("sin espacios")));
        mvc.perform(post("/admin/cursos").with(ADMIN).with(csrf())
                        .param("codigo", "IA401").param("nombre", "Inteligencia artificial").param("creditos", "3"))
                .andExpect(flash().attribute("exito", containsString("Curso creado")));
        mvc.perform(post("/admin/cursos").with(ADMIN).with(csrf())
                        .param("codigo", "ia401").param("nombre", "Otra").param("creditos", "3"))
                .andExpect(flash().attribute("error", containsString("Ya existe un curso")));
        long curso = db.queryForObject("SELECT id FROM curso WHERE codigo = 'IA401'", Long.class);

        mvc.perform(post("/admin/secciones").with(ADMIN).with(csrf()).param("cursoId", String.valueOf(curso))
                        .param("nombre", "a").param("cupo", "30")
                        .param("teoriaDia", "6").param("teoriaInicio", "10:00").param("teoriaFin", "09:00"))
                .andExpect(flash().attribute("error", containsString("terminar después de empezar")));
        mvc.perform(post("/admin/secciones").with(ADMIN).with(csrf()).param("cursoId", String.valueOf(curso))
                        .param("nombre", "a").param("cupo", "30")
                        .param("teoriaDia", "6").param("teoriaInicio", "06:00").param("teoriaFin", "08:00"))
                .andExpect(flash().attribute("error", containsString("entre las 07:00 y las 22:00")));
        mvc.perform(post("/admin/secciones").with(ADMIN).with(csrf()).param("cursoId", String.valueOf(curso))
                        .param("nombre", "a").param("cupo", "30")
                        .param("teoriaDia", "6").param("teoriaInicio", "08:00").param("teoriaFin", "10:00")
                        .param("practicaDia", "6").param("practicaInicio", "10:00").param("practicaFin", "12:00"))
                .andExpect(flash().attribute("exito", containsString("Sección creada")));
        mvc.perform(post("/admin/secciones").with(ADMIN).with(csrf()).param("cursoId", String.valueOf(curso))
                        .param("nombre", "A").param("cupo", "30")
                        .param("teoriaDia", "1").param("teoriaInicio", "08:00").param("teoriaFin", "10:00"))
                .andExpect(flash().attribute("error", containsString("ya tiene una sección A")));

        mvc.perform(get("/oferta").with(PaginasTest.sesion(1)))
                .andExpect(content().string(containsString("Inteligencia artificial")))
                .andExpect(content().string(containsString("Sábado · 10:00–12:00")));
        mvc.perform(get("/admin/oferta").with(ADMIN)).andExpect(status().isOk())
                .andExpect(content().string(containsString("IA401")));
    }

    @Test
    void registrarAlumnoDejaSuCuentaPendiente() throws Exception {
        db.update("DELETE FROM cuenta WHERE correo = 'nuevo.alumno@uni.pe'");
        db.update("DELETE FROM estudiante WHERE codigo = '20249999Z'");

        mvc.perform(post("/admin/alumnos").with(ADMIN).with(csrf()).param("codigo", "20249999z")
                        .param("nombre", "Nuevo Alumno").param("correo", "no-es-correo").param("maxCreditos", "20").param("carrera", "Ingeniería de Software").param("ciclo", "1"))
                .andExpect(flash().attribute("error", containsString("correo válido")));
        mvc.perform(post("/admin/alumnos").with(ADMIN).with(csrf()).param("codigo", "20249999z")
                        .param("nombre", "Nuevo Alumno").param("correo", "Nuevo.Alumno@uni.pe").param("maxCreditos", "20").param("carrera", "Ingeniería de Software").param("ciclo", "1"))
                .andExpect(flash().attribute("exito", containsString("Alumno registrado")));
        mvc.perform(post("/admin/alumnos").with(ADMIN).with(csrf()).param("codigo", "20249999Z")
                        .param("nombre", "Repetido").param("correo", "otro@uni.pe").param("maxCreditos", "20").param("carrera", "Ingeniería de Software").param("ciclo", "1"))
                .andExpect(flash().attribute("error", containsString("Ya existe un alumno")));
        mvc.perform(post("/admin/alumnos").with(ADMIN).with(csrf()).param("codigo", "20248888Y")
                        .param("nombre", "Repetido").param("correo", "ana.torres@uni.pe").param("maxCreditos", "20").param("carrera", "Ingeniería de Software").param("ciclo", "1"))
                .andExpect(flash().attribute("error", containsString("ya pertenece a otra cuenta")));

        mvc.perform(get("/admin/alumnos").with(ADMIN))
                .andExpect(content().string(containsString("20249999Z")))
                .andExpect(content().string(containsString("Sin activar")));
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave").user("20249999Z").password("cualquiera1"))
                .andExpect(redirectedUrl("/login?pendiente"));
    }

    private void matricular(long estudiante, long seccion) throws Exception {
        mvc.perform(post("/matricular").with(PaginasTest.sesion(estudiante)).with(csrf()).param("seccion", String.valueOf(seccion)))
                .andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
    }

    private int cupos(long seccion) {
        return db.queryForObject("SELECT cupo_disponible FROM seccion WHERE id = ?", Integer.class, seccion);
    }
}
