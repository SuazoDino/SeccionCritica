package pe.uni.seccioncritica.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pe.uni.seccioncritica.model.Movimiento;

/**
 * Gestión del administrador de punta a punta por HTTP: editar y desactivar cursos, secciones y alumnos, la ficha
 * del alumno con sus acciones y la apertura y cierre de la matrícula.
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminGestionTest {
    /** Curso y sección propios de esta prueba, para no alterar los datos de demostración. */
    static final long CURSO = 901;
    static final long SECCION = 901;

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    @BeforeEach
    void preparar() {
        limpiar();
        db.update("INSERT INTO curso (id, codigo, nombre, creditos) VALUES (901, 'TS901', 'Taller de pruebas', 3)");
        db.update("INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) VALUES (901, 901, 'A', 2, 2)");
        db.update("INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) VALUES (9010, 901, 'TEORIA', 6, 420, 540)");
    }

    @AfterEach
    void limpiar() {
        db.update("DELETE FROM matricula");
        db.update("DELETE FROM lista_espera");
        db.update("DELETE FROM historial");
        db.update("DELETE FROM calendario");
        db.update("DELETE FROM bitacora");
        db.update("DELETE FROM recuperacion WHERE estudiante_id IN (SELECT id FROM estudiante WHERE codigo = '20999901T')");
        db.update("DELETE FROM cuenta WHERE estudiante_id IN (SELECT id FROM estudiante WHERE codigo = '20999901T')");
        db.update("DELETE FROM estudiante WHERE codigo = '20999901T'");
        db.update("DELETE FROM sesion WHERE seccion_id IN (SELECT id FROM seccion WHERE curso_id = 901)");
        db.update("DELETE FROM seccion WHERE curso_id = 901");
        db.update("UPDATE curso SET prerrequisito = NULL WHERE prerrequisito = 901");
        db.update("DELETE FROM curso WHERE id = 901");
        db.update("UPDATE seccion SET cupo_disponible = cupo_maximo, activo = TRUE");
        db.update("UPDATE curso SET activo = TRUE");
        db.update("UPDATE estudiante SET activo = TRUE");
        db.update("UPDATE estudiante SET nombre = 'Carla Ríos', max_creditos = 12, carrera = 'Ingeniería de Software', ciclo = 2 WHERE id = 6");
        db.update("UPDATE cuenta SET correo = 'carla.rios@uni.pe' WHERE estudiante_id = 6");
        db.update("UPDATE cuenta SET intentos_fallidos = 0, bloqueada_hasta = NULL");
    }

    private ResultActions admin(MockHttpServletRequestBuilder pedido) throws Exception {
        return mvc.perform(pedido.with(FuncionesTest.ADMIN).with(csrf()));
    }

    private ResultActions estudiante(long id, long seccion) throws Exception {
        return mvc.perform(post("/matricular").with(PaginasTest.sesion(id)).with(csrf()).param("seccion", String.valueOf(seccion)));
    }

    private boolean activo(String tabla, long id) {
        return db.queryForObject("SELECT activo FROM " + tabla + " WHERE id = ?", Boolean.class, id);
    }

    // ---------------------------------------------------------------- cursos

    @Test
    void editarCursoValidaPrerrequisitoYCreditos() throws Exception {
        admin(get("/admin/cursos/" + CURSO)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Taller de pruebas")))
                .andExpect(content().string(containsString("Desactivar curso")));
        admin(post("/admin/cursos/" + CURSO).param("nombre", "Taller").param("creditos", "3").param("prerrequisito", "901"))
                .andExpect(flash().attribute("error", containsString("su propio prerrequisito")));
        // CC201 ya depende de CC101: CC101 no puede pasar a depender de un curso que dependa de CC201.
        db.update("UPDATE curso SET prerrequisito = 2 WHERE id = 901");
        admin(post("/admin/cursos/1").param("nombre", "Programación I").param("creditos", "4").param("prerrequisito", "901"))
                .andExpect(flash().attribute("error", containsString("ciclo")));
        admin(post("/admin/cursos/" + CURSO).param("nombre", "Taller").param("creditos", "3").param("prerrequisito", "999999"))
                .andExpect(flash().attribute("error", containsString("no existe")));

        admin(post("/admin/cursos/" + CURSO).param("nombre", "Taller de software").param("creditos", "4").param("prerrequisito", ""))
                .andExpect(redirectedUrl("/admin/cursos/" + CURSO))
                .andExpect(flash().attribute("exito", "Curso actualizado."));
        assertEquals(4, db.queryForObject("SELECT creditos FROM curso WHERE id = 901", Integer.class));
        assertNull(db.queryForObject("SELECT prerrequisito FROM curso WHERE id = 901", Long.class));

        estudiante(1, SECCION).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        admin(post("/admin/cursos/" + CURSO).param("nombre", "Taller de software").param("creditos", "5"))
                .andExpect(flash().attribute("error", containsString("créditos no pueden cambiar")));
        admin(post("/admin/cursos/" + CURSO).param("nombre", "Taller renombrado").param("creditos", "4"))
                .andExpect(flash().attribute("exito", "Curso actualizado."));
    }

    @Test
    void desactivarCursoLoSacaDeLaOfertaSoloSiEstaVacio() throws Exception {
        estudiante(1, SECCION).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        admin(post("/admin/cursos/" + CURSO + "/estado").param("activo", "false"))
                .andExpect(flash().attribute("error", containsString("retíralos antes")));
        assertTrue(activo("curso", CURSO));

        mvc.perform(post("/retirar").with(PaginasTest.sesion(1)).with(csrf()).param("seccion", String.valueOf(SECCION)));
        admin(post("/admin/cursos/" + CURSO + "/estado").param("activo", "false"))
                .andExpect(flash().attribute("exito", containsString("Curso desactivado")));
        assertFalse(activo("curso", CURSO));

        mvc.perform(get("/oferta").with(PaginasTest.sesion(1))).andExpect(content().string(not(containsString("Taller de pruebas"))));
        estudiante(1, SECCION).andExpect(flash().attribute("error", containsString("ya no se ofrece")));
        admin(get("/admin/oferta")).andExpect(content().string(containsString("Inactivo")));
        admin(get("/admin")).andExpect(content().string(containsString("Inactiva")));

        admin(post("/admin/cursos/" + CURSO + "/estado").param("activo", "true"))
                .andExpect(flash().attribute("exito", containsString("Curso activado")));
        mvc.perform(get("/oferta").with(PaginasTest.sesion(1))).andExpect(content().string(containsString("Taller de pruebas")));
    }

    @Test
    void cursoInexistenteDa404() throws Exception {
        admin(get("/admin/cursos/999999")).andExpect(status().isNotFound());
        admin(get("/admin/alumnos/999999")).andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- secciones

    @Test
    void editarSeccionNoCambiaElHorarioConAlumnosDentro() throws Exception {
        admin(get("/admin/secciones/" + SECCION)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Editar sección")))
                .andExpect(content().string(containsString("value=\"07:00\"")));
        admin(post("/admin/secciones/" + SECCION).param("nombre", "b").param("teoriaDia", "6")
                        .param("teoriaInicio", "08:00").param("teoriaFin", "10:00")
                        .param("practicaDia", "7").param("practicaInicio", "08:00").param("practicaFin", "10:00"))
                .andExpect(flash().attribute("exito", "Sección actualizada."));
        assertEquals("B", db.queryForObject("SELECT nombre FROM seccion WHERE id = 901", String.class));
        assertEquals(2, db.queryForObject("SELECT COUNT(*) FROM sesion WHERE seccion_id = 901", Integer.class));

        db.update("INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible) VALUES (902, 901, 'C', 1, 1)");
        db.update("INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) VALUES (9020, 902, 'TEORIA', 6, 420, 540)");
        admin(post("/admin/secciones/902").param("nombre", "B").param("teoriaDia", "6").param("teoriaInicio", "07:00").param("teoriaFin", "09:00"))
                .andExpect(flash().attribute("error", containsString("ya tiene una sección B")));

        estudiante(1, SECCION).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        admin(post("/admin/secciones/" + SECCION).param("nombre", "B").param("teoriaDia", "1")
                        .param("teoriaInicio", "08:00").param("teoriaFin", "10:00"))
                .andExpect(flash().attribute("error", containsString("su horario no puede cambiar")));
        // Mismo horario con otro nombre: se permite aunque haya alumnos.
        admin(post("/admin/secciones/" + SECCION).param("nombre", "D").param("teoriaDia", "6")
                        .param("teoriaInicio", "08:00").param("teoriaFin", "10:00")
                        .param("practicaDia", "7").param("practicaInicio", "08:00").param("practicaFin", "10:00"))
                .andExpect(flash().attribute("exito", "Sección actualizada."));
    }

    @Test
    void desactivarSeccionExigeQueEsteVacia() throws Exception {
        estudiante(1, SECCION).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        admin(post("/admin/secciones/" + SECCION + "/estado").param("activa", "false"))
                .andExpect(flash().attribute("error", containsString("retíralos antes")));
        mvc.perform(post("/retirar").with(PaginasTest.sesion(1)).with(csrf()).param("seccion", String.valueOf(SECCION)));
        admin(post("/admin/secciones/" + SECCION + "/estado").param("activa", "false"))
                .andExpect(flash().attribute("exito", containsString("Sección desactivada")));
        assertFalse(activo("seccion", SECCION));
        admin(get("/admin/secciones/" + SECCION)).andExpect(content().string(containsString("Activar sección")));
        estudiante(1, SECCION).andExpect(flash().attribute("error", containsString("ya no se ofrece")));
        admin(post("/admin/secciones/" + SECCION + "/estado").param("activa", "true"))
                .andExpect(flash().attribute("exito", containsString("Sección activada")));
        assertTrue(activo("seccion", SECCION));
    }

    // ---------------------------------------------------------------- ficha del alumno

    @Test
    void fichaMuestraCursosEsperasEHistorial() throws Exception {
        estudiante(1, 4).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        mvc.perform(post("/espera").with(PaginasTest.sesion(3)).with(csrf()).param("seccion", "4"));
        admin(get("/admin/alumnos/1")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Ana Torres")))
                .andExpect(content().string(containsString("Construcción de software")))
                .andExpect(content().string(containsString("Matrícula excepcional")))
                .andExpect(content().string(containsString("Cuenta activa")));
        admin(get("/admin/alumnos/3")).andExpect(content().string(containsString("Listas de espera")));
        admin(get("/admin/alumnos")).andExpect(content().string(containsString("Ver ficha")));
    }

    @Test
    void editarAlumnoRespetaCreditosYCorreoUnico() throws Exception {
        db.update("UPDATE estudiante SET max_creditos = 12 WHERE id = 6");
        db.update("INSERT INTO matricula (estudiante_id, seccion_id) VALUES (6, 901)");
        db.update("UPDATE seccion SET cupo_disponible = 1 WHERE id = 901");
        admin(post("/admin/alumnos/6").param("nombre", "Carla Ríos").param("correo", "carla.rios@uni.pe")
                        .param("carrera", "Ingeniería de Software").param("ciclo", "2").param("maxCreditos", "2"))
                .andExpect(flash().attribute("error", containsString("no puede ser menor")));
        admin(post("/admin/alumnos/6").param("nombre", "Carla Ríos").param("correo", "ana.torres@uni.pe")
                        .param("carrera", "Ingeniería de Software").param("ciclo", "2").param("maxCreditos", "12"))
                .andExpect(flash().attribute("error", containsString("ya pertenece a otra cuenta")));
        admin(post("/admin/alumnos/6").param("nombre", "Carla Ríos Paz").param("correo", "Carla.Paz@uni.pe")
                        .param("carrera", "Ciencia de la Computación").param("ciclo", "3").param("maxCreditos", "16"))
                .andExpect(redirectedUrl("/admin/alumnos/6"))
                .andExpect(flash().attribute("exito", "Datos del alumno actualizados."));
        assertEquals("carla.paz@uni.pe", db.queryForObject("SELECT correo FROM cuenta WHERE estudiante_id = 6", String.class));
        assertEquals(16, db.queryForObject("SELECT max_creditos FROM estudiante WHERE id = 6", Integer.class));
    }

    @Test
    void desbloquearYReenviarEnlace() throws Exception {
        db.update("UPDATE cuenta SET bloqueada_hasta = CURRENT_TIMESTAMP + INTERVAL '10' MINUTE WHERE estudiante_id = 2");
        admin(get("/admin/alumnos/2")).andExpect(content().string(containsString("Bloqueada por intentos fallidos")));
        admin(post("/admin/alumnos/2/desbloquear")).andExpect(flash().attribute("exito", containsString("Cuenta desbloqueada")));
        assertNull(db.queryForObject("SELECT bloqueada_hasta FROM cuenta WHERE estudiante_id = 2", Object.class));

        admin(post("/admin/alumnos/6/enlace")).andExpect(flash().attribute("exito", containsString("c***@uni.pe")));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM recuperacion WHERE estudiante_id = 6 AND NOT usado", Integer.class));
        admin(post("/admin/alumnos/999999/desbloquear")).andExpect(status().isNotFound());
    }

    @Test
    void alumnoDesactivadoNoIngresaNiSeMatricula() throws Exception {
        estudiante(2, 1).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        admin(post("/admin/alumnos/2/estado").param("activo", "false"))
                .andExpect(flash().attribute("error", containsString("retíralo antes")));
        mvc.perform(post("/retirar").with(PaginasTest.sesion(2)).with(csrf()).param("seccion", "1"));

        admin(post("/admin/alumnos/2/estado").param("activo", "false"))
                .andExpect(flash().attribute("exito", containsString("Alumno desactivado")));
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave").user("20230002B").password("Matricula2026"))
                .andExpect(redirectedUrl("/login?error"));
        estudiante(2, 1).andExpect(flash().attribute("error", containsString("desactivada")));
        admin(post("/admin/alumnos/2/enlace")).andExpect(flash().attribute("error", containsString("actívalo primero")));
        admin(get("/admin/alumnos")).andExpect(content().string(containsString("Desactivados")));

        admin(post("/admin/alumnos/2/estado").param("activo", "true"))
                .andExpect(flash().attribute("exito", containsString("Alumno activado")));
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave").user("20230002B").password("Matricula2026"))
                .andExpect(redirectedUrl("/inicio"));
    }

    // ---------------------------------------------------------------- eliminar

    @Test
    void soloSeEliminaLoQueNuncaSeUso() throws Exception {
        // Con historial (matrícula y retiro): ni la sección ni el curso se pueden borrar.
        estudiante(1, SECCION).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        mvc.perform(post("/retirar").with(PaginasTest.sesion(1)).with(csrf()).param("seccion", String.valueOf(SECCION)));
        admin(get("/admin/cursos/" + CURSO)).andExpect(content().string(not(containsString("Eliminar curso"))));
        admin(post("/admin/secciones/" + SECCION + "/eliminar")).andExpect(redirectedUrl("/admin/secciones/" + SECCION))
                .andExpect(flash().attribute("error", containsString("No se puede eliminar")));
        admin(post("/admin/cursos/" + CURSO + "/eliminar")).andExpect(redirectedUrl("/admin/cursos/" + CURSO))
                .andExpect(flash().attribute("error", containsString("No se puede eliminar")));

        // Sin historia: se borran la sección y luego el curso.
        db.update("DELETE FROM historial");
        admin(get("/admin/secciones/" + SECCION)).andExpect(content().string(containsString("Eliminar sección")));
        admin(post("/admin/secciones/" + SECCION + "/eliminar")).andExpect(redirectedUrl("/admin/cursos/" + CURSO))
                .andExpect(flash().attribute("exito", "Sección eliminada."));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM sesion WHERE seccion_id = 901", Integer.class));
        admin(get("/admin/cursos/" + CURSO)).andExpect(content().string(containsString("Eliminar curso")));
        admin(post("/admin/cursos/" + CURSO + "/eliminar")).andExpect(redirectedUrl("/admin/oferta"))
                .andExpect(flash().attribute("exito", "Curso eliminado."));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM curso WHERE id = 901", Integer.class));

        // CC101 es prerrequisito de CC201 y Ana lo aprobó.
        admin(post("/admin/cursos/1/eliminar")).andExpect(flash().attribute("error", containsString("prerrequisito")));
    }

    @Test
    void eliminarAlumnoRegistradoPorError() throws Exception {
        admin(post("/admin/alumnos").param("codigo", "20999901T").param("nombre", "Alumno Equivocado")
                .param("correo", "equivocado@uni.pe").param("maxCreditos", "20").param("carrera", "Ingeniería de Software")
                .param("ciclo", "1"));
        long id = db.queryForObject("SELECT id FROM estudiante WHERE codigo = '20999901T'", Long.class);
        admin(post("/admin/alumnos/" + id + "/enlace"));
        admin(get("/admin/alumnos/" + id)).andExpect(content().string(containsString("Eliminar alumno")));
        admin(post("/admin/alumnos/" + id + "/eliminar")).andExpect(redirectedUrl("/admin/alumnos"))
                .andExpect(flash().attribute("exito", "Alumno eliminado."));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM cuenta WHERE correo = 'equivocado@uni.pe'", Integer.class));

        // Registrado en 3.er ciclo: se le dan por aprobados los ciclos 1 y 2, y aun así se puede borrar.
        admin(post("/admin/alumnos").param("codigo", "20999902U").param("nombre", "Otro, Alumno")
                .param("correo", "otro@uni.pe").param("maxCreditos", "20").param("carrera", "Ingeniería de Software")
                .param("ciclo", "3"));
        long otro = db.queryForObject("SELECT id FROM estudiante WHERE codigo = '20999902U'", Long.class);
        db.update("INSERT INTO aprobado (estudiante_id, curso_id) VALUES (?, 1)", otro);
        admin(post("/admin/alumnos/" + otro + "/eliminar")).andExpect(flash().attribute("exito", "Alumno eliminado."));
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM aprobado WHERE estudiante_id = ?", Integer.class, otro));

        // Con una matrícula ya tiene historia: solo se puede desactivar.
        estudiante(1, 4).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        admin(get("/admin/alumnos/1")).andExpect(content().string(not(containsString("Eliminar alumno"))));
        admin(post("/admin/alumnos/1/eliminar")).andExpect(redirectedUrl("/admin/alumnos/1"))
                .andExpect(flash().attribute("error", containsString("No se puede eliminar")));
    }

    // ---------------------------------------------------------------- exportar y bitácora

    @Test
    void exportaMatriculadosYEsperaEnCsv() throws Exception {
        db.update("UPDATE estudiante SET nombre = '=HYPERLINK(\"x\")' WHERE id = 6");
        estudiante(1, 4).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        mvc.perform(post("/espera").with(PaginasTest.sesion(3)).with(csrf()).param("seccion", "4"));
        db.update("INSERT INTO lista_espera (estudiante_id, seccion_id) VALUES (6, 4)");

        var respuesta = admin(get("/admin/secciones/4/lista.csv")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("lista-SW301-A.csv")))
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn().getResponse();
        var csv = new String(respuesta.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(csv.startsWith("\uFEFFCódigo de curso;Curso;Sección;Lista;Puesto;Código;Alumno;Correo\r\n"), csv);
        assertTrue(csv.contains("SW301;Construcción de software;A;Matriculado;;20230001A;Ana Torres;ana.torres@uni.pe"), csv);
        assertTrue(csv.contains("En espera;1;20230003C;María Flores"), csv);
        // El nombre que empieza con "=" no se ejecuta como fórmula en Excel.
        assertTrue(csv.contains("En espera;2;20230006F;\"'=HYPERLINK(\"\"x\"\")\""), csv);

        admin(get("/admin/matriculas.csv")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("matriculas-2026-II.csv")))
                .andExpect(content().string(containsString("Ana Torres")));
        admin(get("/admin/secciones/999999/lista.csv")).andExpect(status().isNotFound());

        var alumnos = admin(get("/admin/alumnos.csv")).andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("alumnos-2026-II.csv")))
                .andReturn().getResponse();
        var padron = new String(alumnos.getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(padron.startsWith("\uFEFFCódigo;Apellidos y nombres;Correo;Cuenta;Estado;Créditos matriculados;Máximo de créditos\r\n"), padron);
        assertTrue(padron.contains("20230001A;Ana Torres;ana.torres@uni.pe;Activada;Habilitado;"), padron);
        assertTrue(padron.contains("Sin activar"), padron);
    }

    @Test
    void laBitacoraRegistraQuienCambioQue() throws Exception {
        admin(get("/admin/bitacora")).andExpect(content().string(containsString("Todavía no hay cambios")));
        admin(post("/admin/secciones/" + SECCION + "/cupo").param("cupo", "5"));
        admin(post("/admin/cursos/" + CURSO).param("nombre", "Taller").param("creditos", "4"));
        admin(post("/admin/alumnos/6/enlace"));
        admin(post("/admin/calendario").param("modo", "CERRADA").param("matriculaInicio", "2026-11-16")
                .param("matriculaFin", "2026-12-11").param("retiroLimite", "2026-12-18").param("clasesInicio", "2027-01-11"));
        // Un cambio rechazado no deja rastro.
        admin(post("/admin/cursos/" + CURSO).param("nombre", "Taller").param("creditos", "99"));

        assertEquals(4, db.queryForObject("SELECT COUNT(*) FROM bitacora", Integer.class));
        assertEquals("admin", db.queryForObject("SELECT DISTINCT usuario FROM bitacora", String.class));
        admin(get("/admin/bitacora")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Cupo cambiado")))
                .andExpect(content().string(containsString("TS901 A · Taller de pruebas · 2 → 5")))
                .andExpect(content().string(containsString("créditos 3 → 4")))
                .andExpect(content().string(containsString("Enlace de activación enviado")))
                .andExpect(content().string(containsString("Matrícula cerrada")));
    }

    // ---------------------------------------------------------------- calendario y matrícula excepcional

    @Test
    void cerrarLaMatriculaBloqueaAlAlumnoPeroNoALaCoordinacion() throws Exception {
        admin(get("/admin/calendario")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Calendario de matrícula")))
                .andExpect(content().string(containsString("Matrícula abierta")));
        admin(post("/admin/calendario").param("modo", "CERRADA").param("matriculaInicio", "2026-11-16")
                        .param("matriculaFin", "2026-11-01").param("retiroLimite", "2026-12-18").param("clasesInicio", "2027-01-11"))
                .andExpect(flash().attribute("error", containsString("debe ser después de su apertura")));
        admin(post("/admin/calendario").param("modo", "CERRADA").param("matriculaInicio", "2026-11-16"))
                .andExpect(flash().attribute("error", containsString("Completa todas las fechas")));
        admin(post("/admin/calendario").param("modo", "CERRADA").param("matriculaInicio", "2026-11-16")
                        .param("matriculaFin", "2026-12-11").param("retiroLimite", "2026-12-18").param("clasesInicio", "2027-01-11"))
                .andExpect(flash().attribute("exito", containsString("Calendario de matrícula guardado")));

        admin(get("/admin")).andExpect(content().string(containsString("Matrícula cerrada")));
        mvc.perform(get("/inicio").with(PaginasTest.sesion(1))).andExpect(content().string(containsString("Matrícula cerrada")));
        estudiante(1, 5).andExpect(flash().attribute("error", containsString("cerrada por la coordinación")));

        admin(post("/admin/alumnos/1/matricular").param("seccion", "5"))
                .andExpect(redirectedUrl("/admin/alumnos/1"))
                .andExpect(flash().attribute("exito", "Alumno matriculado."));
        assertEquals("Por la coordinación académica", db.queryForObject(
                "SELECT detalle FROM historial WHERE estudiante_id = 1 AND accion = ?", String.class, Movimiento.Accion.MATRICULA));
        // Las demás reglas se exigen igual: CC201 requiere CC101 aprobado y Luis no lo tiene.
        admin(post("/admin/alumnos/2/matricular").param("seccion", "2"))
                .andExpect(flash().attribute("error", containsString("prerrequisito")));
        admin(post("/admin/alumnos/1/matricular")).andExpect(flash().attribute("error", "Elige la sección."));

        admin(post("/admin/alumnos/1/retirar").param("seccion", "5"))
                .andExpect(flash().attribute("exito", containsString("Alumno retirado")));
        admin(post("/admin/alumnos/1/retirar").param("seccion", "5"))
                .andExpect(flash().attribute("error", containsString("ya no está activa")));
    }

    @Test
    void segunElCalendarioAbreEnSusFechas() throws Exception {
        var hoy = LocalDate.now(Movimiento.ZONA);
        admin(post("/admin/calendario").param("modo", "SEGUN_CALENDARIO")
                        .param("matriculaInicio", hoy.plusDays(3).toString()).param("matriculaFin", hoy.plusDays(10).toString())
                        .param("retiroLimite", hoy.plusDays(12).toString()).param("clasesInicio", hoy.plusDays(20).toString()))
                .andExpect(flash().attribute("exito", containsString("guardado")));
        mvc.perform(get("/inicio").with(PaginasTest.sesion(1))).andExpect(content().string(containsString("Matrícula próxima")));
        estudiante(1, 5).andExpect(flash().attribute("error", containsString("aún no empieza")));

        admin(post("/admin/calendario").param("modo", "SEGUN_CALENDARIO")
                        .param("matriculaInicio", hoy.minusDays(3).toString()).param("matriculaFin", hoy.plusDays(10).toString())
                        .param("retiroLimite", hoy.plusDays(12).toString()).param("clasesInicio", hoy.plusDays(20).toString()))
                .andExpect(flash().attribute("exito", containsString("guardado")));
        estudiante(1, 5).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        mvc.perform(get("/inicio").with(PaginasTest.sesion(1))).andExpect(content().string(containsString("Matrícula abierta")));

        admin(post("/admin/calendario").param("modo", "ABIERTA").param("matriculaInicio", hoy.minusDays(30).toString())
                        .param("matriculaFin", hoy.minusDays(20).toString()).param("retiroLimite", hoy.minusDays(19).toString())
                        .param("clasesInicio", hoy.plusDays(1).toString()))
                .andExpect(flash().attribute("exito", containsString("guardado")));
        estudiante(1, 4).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));
        admin(post("/admin/calendario").param("modo", "OTRO")).andExpect(status().isBadRequest());
    }

    @Test
    void laMatriculaAbreALaHoraIndicada() throws Exception {
        var hoy = LocalDate.now(Movimiento.ZONA);
        admin(get("/admin/calendario"))
                .andExpect(content().string(containsString("name=\"horaApertura\"")))
                .andExpect(content().string(containsString("11:59 p. m. (fin del día)")));
        // Mañana a las 10:00: todavía no abre, y el alumno ve cuándo.
        admin(post("/admin/calendario").param("modo", "SEGUN_CALENDARIO")
                        .param("matriculaInicio", hoy.plusDays(1).toString()).param("horaApertura", "10:00")
                        .param("matriculaFin", hoy.plusDays(10).toString()).param("horaCierre", "18:30")
                        .param("retiroLimite", hoy.plusDays(12).toString()).param("clasesInicio", hoy.plusDays(20).toString()))
                .andExpect(flash().attribute("exito", containsString("guardado")));
        mvc.perform(get("/inicio").with(PaginasTest.sesion(1)))
                .andExpect(content().string(containsString("Matrícula próxima")))
                .andExpect(content().string(containsString("a las 10:00")))
                .andExpect(content().string(containsString("Inicio de matrícula · 10:00")))
                .andExpect(content().string(containsString("Cierre de matrícula · 18:30")));
        estudiante(1, 5).andExpect(flash().attribute("error", containsString("a las 10:00")));
        admin(get("/admin/calendario")).andExpect(content().string(containsString("<option value=\"10:00\" selected")));

        // Abrió ayer a las 23:30: ya se puede.
        admin(post("/admin/calendario").param("modo", "SEGUN_CALENDARIO")
                        .param("matriculaInicio", hoy.minusDays(1).toString()).param("horaApertura", "23:30")
                        .param("matriculaFin", hoy.plusDays(10).toString()).param("horaCierre", "23:59")
                        .param("retiroLimite", hoy.plusDays(12).toString()).param("clasesInicio", hoy.plusDays(20).toString()))
                .andExpect(flash().attribute("exito", containsString("guardado")));
        estudiante(1, 5).andExpect(flash().attribute("exito", containsString("Matrícula confirmada")));

        // El mismo día, el cierre debe ser después de la apertura.
        admin(post("/admin/calendario").param("modo", "SEGUN_CALENDARIO")
                        .param("matriculaInicio", hoy.plusDays(1).toString()).param("horaApertura", "10:00")
                        .param("matriculaFin", hoy.plusDays(1).toString()).param("horaCierre", "09:00")
                        .param("retiroLimite", hoy.plusDays(12).toString()).param("clasesInicio", hoy.plusDays(20).toString()))
                .andExpect(flash().attribute("error", containsString("debe ser después de su apertura")));
    }
}
