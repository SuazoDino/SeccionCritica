package pe.uni.seccioncritica.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import pe.uni.seccioncritica.exception.CreditosExcedidosException;
import pe.uni.seccioncritica.exception.CruceDeHorarioException;
import pe.uni.seccioncritica.exception.CupoNoDisponibleException;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.exception.PrerrequisitoNoCumplidoException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.EstadoSeccion;
import pe.uni.seccioncritica.model.Movimiento;

/**
 * Reglas y carreras de matrícula. Se ejecutan con transacciones reales: las pruebas no envuelven
 * las carreras en una transacción compartida. Cada subclase elige la base de datos.
 */
abstract class ReglasMatriculaTestBase {
    @Autowired MatriculaService service;
    @Autowired JdbcTemplate db;
    @Autowired PlatformTransactionManager transacciones;

    @BeforeEach
    void reiniciar() {
        db.update("DELETE FROM matricula");
        db.update("DELETE FROM lista_espera");
        db.update("DELETE FROM historial");
        db.update("UPDATE seccion SET cupo_disponible = cupo_maximo");
        insertarEstudiantesDeCarrera();
    }

    @Test
    void matriculaYRetiroSonConsistentes() {
        service.matricular(1, 4);
        assertEquals(5, service.creditos(1));
        assertEquals(0, cupos(4));
        service.retirar(1, 4);
        assertEquals(0, service.creditos(1));
        assertEquals(1, cupos(4));
        assertThrows(MatriculaRechazadaException.class, () -> service.retirar(1, 4));
        assertEquals(1, cupos(4));
    }

    @Test
    void rechazaReglasSinConsumirCupo() {
        assertThrows(PrerrequisitoNoCumplidoException.class, () -> service.matricular(2, 2));
        assertEquals(2, cupos(2));
        service.matricular(2, 1);
        assertThrows(CruceDeHorarioException.class, () -> service.matricular(2, 3));
        assertThrows(MatriculaRechazadaException.class, () -> service.matricular(2, 6));
        assertThrows(CreditosExcedidosException.class, () -> service.matricular(2, 4));
        assertEquals(4, service.creditos(2));
        assertEquals(1, cupos(4));
    }

    @Test
    void cupoAgotadoSeRechaza() {
        service.matricular(1, 4);
        assertThrows(CupoNoDisponibleException.class, () -> service.matricular(3, 4));
    }

    @Test
    void ultimoCupoTieneUnSoloGanador() throws Exception {
        var resultados = competirConResultados(new long[][]{{1, 4}, {2, 4}, {3, 4}, {4, 4}, {5, 4}});
        assertEquals(1, resultados.stream().filter(Boolean.TRUE::equals).count());
        assertEquals(4, resultados.stream().filter(Boolean.FALSE::equals).count());
        assertEquals(0, cupos(4));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM matricula WHERE seccion_id = 4", Integer.class));
        assertEquals(1, db.queryForObject("SELECT cupo_maximo - cupo_disponible FROM seccion WHERE id = 4", Integer.class));
        assertEquals(1, db.queryForObject("SELECT COUNT(*) FROM matricula WHERE seccion_id = 4", Integer.class));
    }

    @Test
    void contratosRechazadosNoCambianMatriculasNiCupos() {
        assertEquals(0, db.queryForObject("SELECT COUNT(*) FROM matricula", Integer.class));
        assertThrows(RecursoNoEncontradoException.class, () -> service.matricular(-1, 4));
        assertThrows(PrerrequisitoNoCumplidoException.class, () -> service.matricular(2, 2));
        service.matricular(2, 1);
        var matriculas = db.queryForObject("SELECT COUNT(*) FROM matricula", Integer.class);
        var cupoSeccion4 = cupos(4);
        assertThrows(CruceDeHorarioException.class, () -> service.matricular(2, 3));
        assertThrows(MatriculaRechazadaException.class, () -> service.matricular(2, 6));
        assertThrows(CreditosExcedidosException.class, () -> service.matricular(2, 4));
        assertEquals(matriculas, db.queryForObject("SELECT COUNT(*) FROM matricula", Integer.class));
        assertEquals(cupoSeccion4, cupos(4));
    }

    @Test
    void retiroHaceRollbackSiFallaLaLiberacionDelCupo() {
        service.matricular(1, 4);
        // Inyección controlada: la matrícula existe, pero el cupo está en su máximo.
        // El UPDATE +1 viola el CHECK y debe revertir también el DELETE anterior.
        db.update("UPDATE seccion SET cupo_disponible = cupo_maximo WHERE id = 4");

        assertThrows(DataAccessException.class, () -> service.retirar(1, 4));
        assertEquals(1, db.queryForObject(
                "SELECT COUNT(*) FROM matricula WHERE estudiante_id = 1 AND seccion_id = 4", Integer.class));
        assertEquals(1, cupos(4));
    }

    @Test
    void solicitudesDelMismoEstudianteRespetanElHorario() throws Exception {
        assertEquals(1, competir(new long[][]{{2, 1}, {2, 3}}));
        assertEquals(4, service.creditos(2));
    }

    @Test
    void solicitudesDelMismoEstudianteRespetanLosCreditos() throws Exception {
        assertEquals(1, competir(new long[][]{{2, 4}, {2, 5}}));
        assertTrue(service.creditos(2) <= 8);
    }

    @Test
    void inexistentesNoAlteranLosCupos() {
        assertThrows(RecursoNoEncontradoException.class, () -> service.matricular(999, 4));
        assertThrows(RecursoNoEncontradoException.class, () -> service.matricular(1, 999));
        assertThrows(RecursoNoEncontradoException.class, () -> service.estudiante(999));
        assertThrows(RecursoNoEncontradoException.class, () -> service.matricular(0, 4));
        assertThrows(RecursoNoEncontradoException.class, () -> service.retirar(1, -4));
        assertEquals(1, cupos(4));
    }

    @Test
    void ofertaFiltraPrerrequisitosYAprobados() {
        assertTrue(service.oferta(2).stream().noneMatch(c -> c.curso().codigo().equals("CC201")));
        assertTrue(service.oferta(1).stream().noneMatch(c -> c.curso().codigo().equals("CC101")));
        var estructuras = service.oferta(1).stream().filter(c -> c.curso().codigo().equals("CC201")).findFirst().orElseThrow();
        assertEquals(2, estructuras.secciones().size());
        estructuras.secciones().forEach(s -> assertEquals(2, s.sesiones().size()));
        assertThrows(MatriculaRechazadaException.class, () -> service.matricular(1, 1));
    }

    @Test
    void crucesConTeoriaSePermiten() {
        // Teoría de CC201 y práctica de CC301 coinciden el martes 10–12.
        service.matricular(3, 2);
        service.matricular(3, 5);
        assertEquals(8, service.creditos(3));
        assertEquals(4, service.agenda(3).size());
        assertEquals(2, service.inscripciones(3).size());
    }

    @Test
    void teoriaTeoriaSePermiteYHorariosContiguosTambien() {
        db.update("UPDATE sesion SET inicio = 720, fin = 840 WHERE id = 31");
        try {
            service.matricular(2, 1);
            service.matricular(2, 3);
            assertEquals(8, service.creditos(2));
        } finally {
            db.update("UPDATE sesion SET inicio = 660, fin = 780 WHERE id = 31");
        }
    }

    private int cupos(long seccion) {
        return db.queryForObject("SELECT cupo_disponible FROM seccion WHERE id = ?", Integer.class, seccion);
    }

    private int competir(long[][] solicitudes) throws Exception {
        return (int) competirConResultados(solicitudes).stream().filter(Boolean.TRUE::equals).count();
    }

    private java.util.List<Boolean> competirConResultados(long[][] solicitudes) throws Exception {
        try (var executor = Executors.newFixedThreadPool(solicitudes.length)) {
            var listos = new CountDownLatch(solicitudes.length);
            var salida = new CountDownLatch(1);
            var tareas = IntStream.range(0, solicitudes.length).mapToObj(i -> executor.submit(() -> {
                listos.countDown();
                if (!salida.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("No se inició la carrera");
                try {
                    service.matricular(solicitudes[i][0], solicitudes[i][1]);
                    return 1;
                } catch (MatriculaRechazadaException e) {
                    return 0;
                }
            })).toList();
            assertTrue(listos.await(10, TimeUnit.SECONDS));
            salida.countDown();
            return tareas.stream().map(tarea -> {
                try {
                    return tarea.get(15, TimeUnit.SECONDS) == 1;
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }).toList();
        }
    }

    @Test
    void laVacanteLiberadaPasaAlPrimeroDeLaListaDeEspera() {
        service.matricular(1, 4);                       // Construcción de software A: cupo 1
        assertThrows(MatriculaRechazadaException.class, () -> service.unirseEspera(2, 5)); // tiene vacantes
        service.unirseEspera(3, 4);
        service.unirseEspera(4, 4);
        assertThrows(MatriculaRechazadaException.class, () -> service.unirseEspera(3, 4)); // ya espera

        service.retirar(1, 4);
        assertEquals(0, cupos(4), "la vacante liberada se asignó en el mismo retiro");
        assertEquals(5, service.creditos(3));
        assertEquals(1, enEspera(4), "el segundo sigue esperando");
        assertEquals(List.of("ASIGNADA", "ESPERA"), acciones(3));

        service.salirEspera(4, 4);
        assertEquals(0, enEspera(4));
        assertThrows(MatriculaRechazadaException.class, () -> service.salirEspera(4, 4));
    }

    @Test
    void quienYaNoCumpleLasReglasSaleDeLaFilaYLaVacantePasaAlSiguiente() {
        service.matricular(1, 4);
        service.unirseEspera(2, 4);                    // Luis: 8 créditos máximo, el curso tiene 5
        service.unirseEspera(3, 4);
        service.matricular(2, 1);                      // Luis suma 4: ahora 4 + 5 excede su máximo
        service.retirar(1, 4);

        assertEquals(4, service.creditos(2), "Luis no recibió la vacante");
        assertEquals(5, service.creditos(3), "María, la siguiente, sí");
        assertEquals("DESCARTADA", acciones(2).get(0));
        assertEquals(0, enEspera(4));
    }

    @Test
    void entrarALaFilaExigeLasReglasQueNoDependenDelCupo() {
        db.update("UPDATE seccion SET cupo_disponible = 0 WHERE id = 2");
        assertThrows(PrerrequisitoNoCumplidoException.class, () -> service.unirseEspera(2, 2));
        service.matricular(2, 1);
        db.update("UPDATE seccion SET cupo_disponible = 0 WHERE id = 3");
        assertThrows(CruceDeHorarioException.class, () -> service.unirseEspera(2, 3));
        assertEquals(0, enEspera(2) + enEspera(3));
    }

    @Test
    void matricularseEnOtraSeccionSacaDeLaFilaDelCurso() {
        service.matricular(1, 4);
        db.update("UPDATE seccion SET cupo_disponible = 0 WHERE id = 6");   // Programación I B llena
        service.unirseEspera(2, 6);
        service.matricular(2, 1);                                           // toma la sección A
        assertEquals(0, enEspera(6));
        assertEquals(List.of("MATRICULA", "ESPERA"), acciones(2));
    }

    /**
     * El cruce que antes podía interbloquear: María (primera en la fila) está en medio de otra operación
     * cuando Ana se retira. El retiro ya no espera a María: termina al instante, la vacante queda reservada
     * para la fila (nadie puede saltársela) y el barrido se la asigna cuando María queda libre.
     */
    @Test
    void elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo() throws Exception {
        service.matricular(1, 4);
        service.unirseEspera(3, 4);
        var mariaBloqueada = new CountDownLatch(1);
        var retiroTerminado = new CountDownLatch(1);

        try (var executor = Executors.newSingleThreadExecutor()) {
            // Otra transacción de María: la bloquea, espera a que termine el retiro y luego usa la sección.
            var operacionDeMaria = executor.submit(() -> new TransactionTemplate(transacciones).executeWithoutResult(t -> {
                db.queryForList("SELECT id FROM estudiante WHERE id = 3 FOR UPDATE");
                mariaBloqueada.countDown();
                try {
                    assertTrue(retiroTerminado.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
                db.queryForList("SELECT id FROM seccion WHERE id = 4 FOR UPDATE");
            }));
            assertTrue(mariaBloqueada.await(10, TimeUnit.SECONDS));

            // Antes, el retiro bloqueaba la sección y se quedaba esperando a María: ciclo de esperas.
            assertTimeoutPreemptively(java.time.Duration.ofSeconds(3), () -> service.retirar(1, 4));
            retiroTerminado.countDown();
            operacionDeMaria.get(10, TimeUnit.SECONDS);
        }

        assertEquals(1, cupos(4), "la vacante quedó libre pero reservada para la fila");
        assertEquals(1, enEspera(4));
        var reservada = assertThrows(CupoNoDisponibleException.class, () -> service.matricular(4, 4));
        assertTrue(reservada.getMessage().contains("reservadas para su lista de espera"));
        assertFalse(service.oferta(4).stream().flatMap(c -> c.secciones().stream())
                .filter(o -> o.seccion().id() == 4).findFirst().orElseThrow().abierta());

        assertEquals(1, service.atenderListasDeEspera());
        assertEquals(0, cupos(4));
        assertEquals(5, service.creditos(3));
        assertEquals(0, service.atenderListasDeEspera(), "el barrido es idempotente");
    }

    @Test
    void laOfertaAnticipaPorQueNoPuedesMatricularte() {
        service.matricular(2, 1);                       // Luis: Programación I A, 4 de 8 créditos
        db.update("UPDATE seccion SET cupo_disponible = 0 WHERE id = 5");
        var estados = new java.util.HashMap<Long, EstadoSeccion>();
        var motivos = new java.util.HashMap<Long, String>();
        service.oferta(2).forEach(c -> c.secciones().forEach(o -> {
            estados.put(o.seccion().id(), o.estado());
            motivos.put(o.seccion().id(), o.motivo());
        }));
        assertEquals(EstadoSeccion.MATRICULADO, estados.get(1L));
        assertEquals(EstadoSeccion.CAMBIO_POSIBLE, estados.get(6L), "Programación I B no cruza: puede cambiarse");
        assertEquals(EstadoSeccion.CRUCE, estados.get(3L));
        assertTrue(motivos.get(3L).contains("Programación I"));
        assertEquals(EstadoSeccion.EXCEDE_CREDITOS, estados.get(4L));
        assertEquals("Necesitas 5 créditos y te quedan 4.", motivos.get(4L));
        assertEquals(EstadoSeccion.LLENA, estados.get(5L));
        assertEquals(EstadoSeccion.DISPONIBLE, estados.get(8L));

        // Lo que la oferta anticipa coincide con lo que la matrícula rechaza.
        assertThrows(CruceDeHorarioException.class, () -> service.matricular(2, 3));
        assertThrows(CreditosExcedidosException.class, () -> service.matricular(2, 4));
        service.unirseEspera(2, 5);
        assertEquals(EstadoSeccion.EN_ESPERA, service.oferta(2).stream().flatMap(c -> c.secciones().stream())
                .filter(o -> o.seccion().id() == 5).findFirst().orElseThrow().estado());
    }

    // ---------------------------------------------------------------- cambio de sección

    @Test
    void elCambioDeSeccionMueveLaVacanteEnUnSoloPaso() {
        service.matricular(2, 1);                       // Luis: Programación I A
        service.cambiarSeccion(2, 1, 6);                // → Programación I B
        assertEquals(List.of(6L), db.queryForList("SELECT seccion_id FROM matricula WHERE estudiante_id = 2", Long.class));
        assertEquals(3, cupos(1), "la vacante de A se liberó");
        assertEquals(1, cupos(6), "B tiene una vacante menos");
        assertEquals(4, service.creditos(2), "los créditos no cambian");
        assertEquals(Movimiento.Accion.CAMBIO, acciones(2).get(0));
        assertEquals("Desde la sección A", service.historial(2).get(0).detalle());
        assertEquals("Cambio de sección", service.historial(2).get(0).etiqueta());
    }

    @Test
    void unCambioRechazadoConservaLaSeccionActual() {
        service.matricular(2, 1);
        db.update("UPDATE seccion SET cupo_disponible = 0 WHERE id = 6");
        var b = service.oferta(2).stream().flatMap(c -> c.secciones().stream())
                .filter(o -> o.seccion().id() == 6).findFirst().orElseThrow();
        assertEquals(EstadoSeccion.OTRA_SECCION, b.estado());
        assertEquals("Ya estás en la sección A. Esta no tiene vacantes libres para cambiarte.", b.motivo());

        assertThrows(CupoNoDisponibleException.class, () -> service.cambiarSeccion(2, 1, 6));
        assertEquals(List.of(1L), db.queryForList("SELECT seccion_id FROM matricula WHERE estudiante_id = 2", Long.class));
        assertEquals(2, cupos(1), "conserva su vacante en A");
        assertEquals(0, cupos(6));
        assertEquals(List.of(Movimiento.Accion.MATRICULA), acciones(2));
    }

    @Test
    void elCambioValidaOrigenYDestino() {
        service.matricular(2, 1);
        assertEquals("Ya estás en esa sección.",
                assertThrows(MatriculaRechazadaException.class, () -> service.cambiarSeccion(2, 1, 1)).getMessage());
        assertEquals("Solo puedes cambiarte a otra sección del mismo curso.",
                assertThrows(MatriculaRechazadaException.class, () -> service.cambiarSeccion(2, 1, 3)).getMessage());
        assertEquals("Ya no estás matriculado en la sección B.",
                assertThrows(MatriculaRechazadaException.class, () -> service.cambiarSeccion(2, 6, 1)).getMessage());
        assertThrows(RecursoNoEncontradoException.class, () -> service.cambiarSeccion(2, 1, 999_999));
        assertThrows(RecursoNoEncontradoException.class, () -> service.cambiarSeccion(2, 0, 6));
        assertEquals(2, cupos(1));
        assertEquals(2, cupos(6));
    }

    @Test
    void elCambioEvaluaElCruceSinContarLaSeccionPropia() {
        try {
            // La práctica de Programación I B pasa al mismo horario que la de A (miércoles 10–12).
            db.update("UPDATE sesion SET dia = 3, inicio = 600, fin = 720 WHERE id = 61");
            service.matricular(2, 1);
            var b = service.oferta(2).stream().flatMap(c -> c.secciones().stream())
                    .filter(o -> o.seccion().id() == 6).findFirst().orElseThrow();
            assertEquals(EstadoSeccion.CAMBIO_POSIBLE, b.estado(), "su propia práctica no cuenta como cruce");
            service.cambiarSeccion(2, 1, 6);
            assertEquals(List.of(6L), db.queryForList("SELECT seccion_id FROM matricula WHERE estudiante_id = 2", Long.class));

            // Con otro curso sí cuenta: Bases de datos A tiene práctica martes 10–12.
            service.cambiarSeccion(2, 6, 1);
            service.matricular(2, 5);
            db.update("UPDATE sesion SET dia = 2, inicio = 600, fin = 720 WHERE id = 61");
            assertThrows(CruceDeHorarioException.class, () -> service.cambiarSeccion(2, 1, 6));
            assertEquals(List.of(1L, 5L), db.queryForList(
                    "SELECT seccion_id FROM matricula WHERE estudiante_id = 2 ORDER BY seccion_id", Long.class));
        } finally {
            db.update("UPDATE sesion SET dia = 6, inicio = 480, fin = 600 WHERE id = 61");
        }
    }

    @Test
    void laVacanteQueDejaElCambioPasaALaFila() {
        try {
            service.matricular(2, 1);
            db.update("UPDATE seccion SET cupo_maximo = 1, cupo_disponible = 0 WHERE id = 1");
            service.unirseEspera(4, 1);
            service.cambiarSeccion(2, 1, 6);
            assertEquals(List.of(1L), db.queryForList("SELECT seccion_id FROM matricula WHERE estudiante_id = 4", Long.class));
            assertEquals(Movimiento.Accion.ASIGNADA, acciones(4).get(0));
            assertEquals(0, enEspera(1));
        } finally {
            db.update("UPDATE seccion SET cupo_maximo = 3 WHERE id = 1");
        }
    }

    /**
     * Carrera por la última vacante de B: Luis se cambia desde A mientras otro estudiante se matricula en B.
     * Gana uno solo, y si pierde Luis conserva su vacante en A: nunca queda sin sección.
     */
    @Test
    void elCambioCompiteLimpioPorLaUltimaVacante() throws Exception {
        for (int ronda = 0; ronda < 5; ronda++) {
            reiniciar();
            service.matricular(2, 1);
            db.update("UPDATE seccion SET cupo_disponible = 1 WHERE id = 6");
            var listos = new CountDownLatch(2);
            var salida = new CountDownLatch(1);
            try (var executor = Executors.newFixedThreadPool(2)) {
                var cambio = executor.submit(() -> intentar(listos, salida, () -> service.cambiarSeccion(2, 1, 6)));
                var directa = executor.submit(() -> intentar(listos, salida, () -> service.matricular(4, 6)));
                assertTrue(listos.await(10, TimeUnit.SECONDS));
                salida.countDown();
                boolean cambio_ok = cambio.get(15, TimeUnit.SECONDS);
                boolean directa_ok = directa.get(15, TimeUnit.SECONDS);
                assertTrue(cambio_ok ^ directa_ok, "exactamente uno obtiene la vacante");
                assertEquals(0, cupos(6));
                assertEquals(1, db.queryForObject("""
                        SELECT COUNT(*) FROM matricula m JOIN seccion s ON s.id = m.seccion_id
                        WHERE m.estudiante_id = 2 AND s.curso_id = 1""", Integer.class), "Luis sigue en una sección");
                assertEquals(cambio_ok ? 3 : 2, cupos(1));
            }
        }
    }

    private static boolean intentar(CountDownLatch listos, CountDownLatch salida, Runnable accion) throws Exception {
        listos.countDown();
        if (!salida.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("No se inició la carrera");
        try {
            accion.run();
            return true;
        } catch (MatriculaRechazadaException e) {
            return false;
        }
    }

    private int enEspera(long seccion) {
        return db.queryForObject("SELECT COUNT(*) FROM lista_espera WHERE seccion_id = ?", Integer.class, seccion);
    }

    /** Acciones del historial del estudiante, de la más reciente a la más antigua. */
    private List<String> acciones(long estudiante) {
        return service.historial(estudiante).stream().map(m -> m.accion()).toList();
    }

    private void insertarEstudiantesDeCarrera() {
        for (long id = 4; id <= 5; id++) {
            if (db.queryForObject("SELECT COUNT(*) FROM estudiante WHERE id = ?", Integer.class, id) == 0) {
                db.update("INSERT INTO estudiante(id, nombre, codigo, max_creditos) VALUES (?, ?, ?, ?)",
                        id, "Concurrente " + id, "TEST" + id, 20);
            }
        }
    }
}
