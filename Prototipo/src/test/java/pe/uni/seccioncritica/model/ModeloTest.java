package pe.uni.seccioncritica.model;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Lógica del modelo que antes solo cubrían pruebas de integración lentas. Pruebas unitarias FIRST:
 * rápidas, sin Spring ni base de datos, deterministas (fechas fijas) y autovalidadas.
 */
class ModeloTest {
    static final Sesion PRACTICA_10_12 = new Sesion(1, 1, TipoSesion.PRACTICA, 3, 600, 720);

    static EventoAgenda practica(int dia, int inicio, int fin) {
        return new EventoAgenda(9, TipoSesion.PRACTICA, dia, inicio, fin, 2, "MA201", "Matemática discreta", "A");
    }

    @Test
    void soloLasPracticasQueSeSolapanSeCruzan() {
        assertTrue(PRACTICA_10_12.cruzaPracticaCon(practica(3, 660, 780)), "11–13 se solapa con 10–12");
        assertTrue(PRACTICA_10_12.cruzaPracticaCon(practica(3, 540, 660)), "9–11 se solapa con 10–12");
        assertFalse(PRACTICA_10_12.cruzaPracticaCon(practica(3, 720, 840)), "contiguas (12:00) no se cruzan");
        assertFalse(PRACTICA_10_12.cruzaPracticaCon(practica(3, 480, 600)), "contiguas (10:00) no se cruzan");
        assertFalse(PRACTICA_10_12.cruzaPracticaCon(practica(4, 600, 720)), "otro día");
        var teoria = new EventoAgenda(9, TipoSesion.TEORIA, 3, 600, 720, 2, "MA201", "Matemática discreta", "A");
        assertFalse(PRACTICA_10_12.cruzaPracticaCon(teoria), "con teoría no cuenta");
    }

    @Test
    void elHorarioSeFormateaConDiaYHoras() {
        assertEquals("Miércoles · 10:00 a. m.–12:00 p. m.", PRACTICA_10_12.horario());
        assertEquals("10:00 a. m.–12:00 p. m.", PRACTICA_10_12.horas());
        assertEquals("Lunes · 7:05 a. m.–10:00 p. m.", BloqueHorario.formatear(1, 425, 1320));
        assertEquals("Jueves · 8:00–10:00 a. m.", BloqueHorario.formatear(4, 480, 600));
        assertEquals("Viernes · 2:00–4:30 p. m.", BloqueHorario.formatear(5, 840, 990));
        assertEquals("12:00 a. m.", BloqueHorario.doce(0, true));
        assertEquals("10:00 p. m.–12:00 a. m.", BloqueHorario.rango(1320, 1440));
        assertEquals("Práctica", TipoSesion.PRACTICA.etiqueta());
    }

    @Test
    void ultimasVacantesSoloCuandoYaHayMatriculados() {
        assertFalse(oferta(2, 2, 0).pocasVacantes(), "2 de 2 libres: sección vacía");
        assertFalse(oferta(1, 1, 0).pocasVacantes(), "cupo 1 aún libre: nadie se matriculó todavía");
        assertTrue(oferta(3, 1, 0).pocasVacantes(), "queda 1");
        assertFalse(oferta(3, 2, 0).pocasVacantes(), "quedan 2 de 3");
        assertTrue(oferta(40, 10, 0).pocasVacantes(), "un cuarto del cupo");
        assertFalse(oferta(40, 11, 0).pocasVacantes());
        assertFalse(oferta(3, 1, 2).pocasVacantes(), "reservada para la fila: no está abierta");
        assertFalse(oferta(3, 0, 0).abierta());
        assertTrue(oferta(3, 3, 0).abierta());
        assertEquals(67, oferta(3, 1, 0).ocupacion());
    }

    @Test
    void elCursoResumeElEstadoDeSusSecciones() {
        var matriculado = new CursoOferta(CURSO, List.of(oferta(EstadoSeccion.MATRICULADO), oferta(EstadoSeccion.OTRA_SECCION)));
        assertTrue(matriculado.matriculado());
        assertEquals("A", matriculado.seccionMatriculada());
        assertEquals("matriculado", matriculado.filtro());
        var disponible = new CursoOferta(CURSO, List.of(oferta(EstadoSeccion.LLENA), oferta(EstadoSeccion.DISPONIBLE)));
        assertTrue(disponible.disponible());
        assertFalse(disponible.matriculado());
        assertEquals("disponible", disponible.filtro());
        var bloqueado = new CursoOferta(CURSO, List.of(oferta(EstadoSeccion.CRUCE)));
        assertEquals("otro", bloqueado.filtro());
        assertFalse(bloqueado.enEspera());
        assertTrue(new CursoOferta(CURSO, List.of(new SeccionOferta(SECCION, List.of(), 1, 1, EstadoSeccion.EN_ESPERA, null))).enEspera());
    }

    @Test
    void lasFechasClaveCuentanLosDiasQueFaltan() {
        var hoy = LocalDate.of(2026, 11, 27);
        assertEquals("Hoy", new FechaClave("Cierre", hoy, hoy).cuando());
        assertEquals("Mañana", new FechaClave("Cierre", hoy.plusDays(1), hoy).cuando());
        assertEquals("En 2 días", new FechaClave("Cierre", hoy.plusDays(2), hoy).cuando());
        var pasada = new FechaClave("Inicio", hoy.minusDays(1), hoy);
        assertEquals("Ya pasó", pasada.cuando());
        assertTrue(pasada.pasada());
        assertFalse(new FechaClave("Cierre", hoy, hoy).pasada());
        var cierre = new FechaClave("Cierre", LocalDate.of(2026, 12, 11), hoy);
        assertEquals(14, cierre.dias());
        assertEquals("11", cierre.dia());
        assertEquals("DIC", cierre.mes());
    }

    @Test
    void datosDelEstudianteParaElPortal() {
        var ana = new Estudiante(1, "Ana Torres", "20230001A", 12, "Ingeniería de Software", 5);
        assertEquals("AT", ana.iniciales());
        assertEquals("Ana", ana.primerNombre());
        assertEquals("A", ana.inicial());
        assertEquals("5.° ciclo", ana.cicloTexto());
        assertEquals("M", new Estudiante(2, "maría", "X", 1, "C", 1).iniciales());
        assertEquals("MF", new Estudiante(3, "  María  José   Flores ", "X", 1, "C", 1).iniciales());
    }

    @Test
    void elCorreoSeMuestraOcultoYLaCuentaSabeSiEstaActiva() {
        var cuenta = new Cuenta(1, "20230001A", "Ana Torres", "ana.torres@uni.pe", "hash", false);
        assertEquals("a***@uni.pe", cuenta.correoOculto());
        assertEquals("x@uni.pe", new Cuenta(1, "C", "N", "x@uni.pe", null, false).correoOculto(), "muy corto para ocultar");
        assertTrue(cuenta.activa());
        assertFalse(new Cuenta(1, "C", "N", "x@uni.pe", null, false).activa());
    }

    @Test
    void indicadoresDeOcupacionEInicio() {
        var ocupacion = new OcupacionSeccion(1, "SW301", "Construcción", "A", 4, 1, 2, true);
        assertEquals(3, ocupacion.ocupados());
        assertEquals(75, ocupacion.porcentaje());
        assertFalse(ocupacion.llena());
        assertTrue(new OcupacionSeccion(1, "SW301", "Construcción", "A", 4, 0, 0, true).llena());
        var ana = new Estudiante(1, "Ana Torres", "20230001A", 12, "Software", 5);
        var inicio = new Inicio(ana, 9, "", 0, List.of(), List.of(), null, null, "", true, List.of(), List.of(), List.of());
        assertEquals(3, inicio.creditosLibres());
        assertEquals(75, inicio.porcentajeCreditos());
        assertEquals(0, new Inicio(ana, 14, "", 0, List.of(), List.of(), null, null, "", true, List.of(), List.of(), List.of()).creditosLibres());
    }

    static final Curso CURSO = new Curso(1, "CC101", "Programación I", 4, null);
    static final Seccion SECCION = new Seccion(1, 1, "A", 3, 3);

    static SeccionOferta oferta(int maximo, int disponible, int enEspera) {
        return new SeccionOferta(new Seccion(1, 1, "A", maximo, disponible), List.of(), enEspera, null,
                EstadoSeccion.DISPONIBLE, null);
    }

    static SeccionOferta oferta(EstadoSeccion estado) {
        return new SeccionOferta(SECCION, List.of(), 0, null, estado, null);
    }

    @Test
    void elCalendarioAbreYCierraALaHoraExacta() {
        var dia = java.time.LocalDate.of(2026, 12, 19);
        var c = new ConfiguracionCalendario(ModoMatricula.SEGUN_CALENDARIO, dia, dia.plusDays(5), dia.plusDays(6),
                dia.plusDays(9), java.time.LocalTime.of(10, 0), null);
        assertEquals(dia.atTime(10, 0), c.apertura());
        // Sin hora de cierre rige 23:59, y el último minuto cuenta completo.
        assertEquals(dia.plusDays(5).atTime(23, 59, 59), c.cierre());
        var sinHoras = new ConfiguracionCalendario(ModoMatricula.ABIERTA, dia, dia, dia, dia);
        assertEquals(dia.atStartOfDay(), sinHoras.apertura());
        var sinFechas = new ConfiguracionCalendario(ModoMatricula.ABIERTA, null, null, null, null);
        assertNull(sinFechas.apertura());
        assertNull(sinFechas.cierre());
    }
}
