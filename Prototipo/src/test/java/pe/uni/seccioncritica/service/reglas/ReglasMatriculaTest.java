package pe.uni.seccioncritica.service.reglas;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import pe.uni.seccioncritica.exception.CreditosExcedidosException;
import pe.uni.seccioncritica.exception.CruceDeHorarioException;
import pe.uni.seccioncritica.exception.CupoNoDisponibleException;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.exception.PrerrequisitoNoCumplidoException;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.EstadoSeccion;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.EventoAgenda;
import pe.uni.seccioncritica.model.Inscripcion;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.Sesion;
import pe.uni.seccioncritica.model.TipoSesion;
import pe.uni.seccioncritica.service.reglas.Solicitud.Origen;

/** Cada regla por separado y en conjunto, sin base de datos ni Spring: las reglas son objetos puros. */
class ReglasMatriculaTest {
    static final Estudiante LUIS = new Estudiante(2, "Luis Ramos", "20230002B", 8, "Ingeniería de Sistemas", 3);
    static final Curso PROGRAMACION = new Curso(1, "CC101", "Programación I", 4, null);
    static final Curso ESTRUCTURAS = new Curso(2, "CC201", "Estructuras de datos", 4, 1L);
    static final Curso CONSTRUCCION = new Curso(4, "SW301", "Construcción de software", 5, null);
    static final Seccion LIBRE = new Seccion(10, 1, "A", 3, 3);
    static final Seccion LLENA = new Seccion(11, 4, "A", 1, 0);
    /** Práctica del miércoles 10:00–12:00. */
    static final Sesion PRACTICA_MIERCOLES = new Sesion(1, 10, TipoSesion.PRACTICA, 3, 600, 720);

    final ReglasMatricula reglas = new ReglasMatricula((ReglaMatricula) null);

    static ContextoEstudiante contexto(Set<Long> aprobados, Map<Long, Inscripcion> inscripciones, int creditos,
                                       List<EventoAgenda> agenda) {
        return new ContextoEstudiante(LUIS, aprobados, inscripciones, creditos, agenda);
    }

    static Solicitud pedir(ContextoEstudiante ctx, Curso curso, Seccion seccion, List<Sesion> sesiones, int enEspera,
                           Origen origen) {
        return new Solicitud(ctx, curso, seccion, sesiones, enEspera, origen);
    }

    static final ContextoEstudiante NUEVO = contexto(Set.of(), Map.of(), 0, List.of());

    @Test
    void sinImpedimentosSePuedeMatricular() {
        assertTrue(reglas.primero(pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 0, Origen.DIRECTA)).isEmpty());
        assertEquals(6, reglas.cantidad(), "seis reglas sin la de plazo");
    }

    @Test
    void cadaReglaLanzaSuExcepcion() {
        var aprobado = contexto(Set.of(1L), Map.of(), 0, List.of());
        assertExcepcion(MatriculaRechazadaException.class, pedir(aprobado, PROGRAMACION, LIBRE, List.of(), 0, Origen.DIRECTA));
        assertExcepcion(PrerrequisitoNoCumplidoException.class, pedir(NUEVO, ESTRUCTURAS, LIBRE, List.of(), 0, Origen.DIRECTA));
        assertExcepcion(CupoNoDisponibleException.class, pedir(NUEVO, CONSTRUCCION, LLENA, List.of(), 0, Origen.DIRECTA));
        var conCuatro = contexto(Set.of(), Map.of(), 4, List.of());
        assertExcepcion(CreditosExcedidosException.class, pedir(conCuatro, CONSTRUCCION, LIBRE, List.of(), 0, Origen.DIRECTA));
        var conPractica = contexto(Set.of(), Map.of(), 0, List.of(new EventoAgenda(9, TipoSesion.PRACTICA, 3, 660, 780, 3, "MA201", "Matemática discreta", "A")));
        var cruce = assertExcepcion(CruceDeHorarioException.class,
                pedir(conPractica, PROGRAMACION, LIBRE, List.of(PRACTICA_MIERCOLES), 0, Origen.DIRECTA));
        assertTrue(cruce.getMessage().contains("Matemática discreta"));
    }

    @Test
    void llegarExactamenteAlMaximoDeCreditosEstaPermitido() {
        // Luis tiene 8 de máximo: con 4 matriculados, un curso de 4 lo deja justo en 8 (permitido); uno de 5, no.
        var conCuatro = contexto(Set.of(), Map.of(), 4, List.of());
        assertTrue(reglas.primero(pedir(conCuatro, PROGRAMACION, LIBRE, List.of(), 0, Origen.DIRECTA)).isEmpty());
        assertEquals("Necesitas 5 créditos y te quedan 4.",
                reglas.primero(pedir(conCuatro, CONSTRUCCION, LIBRE, List.of(), 0, Origen.DIRECTA)).orElseThrow().motivo());
    }

    @Test
    void unaSeccionPorCursoDistingueLaPropiaDeOtra() {
        var inscrito = contexto(Set.of(), Map.of(1L, new Inscripcion(10, "A", "CC101", "Programación I", 4, 1)), 4, List.of());
        assertEquals(EstadoSeccion.MATRICULADO, reglas.primero(pedir(inscrito, PROGRAMACION, LIBRE, List.of(), 0, Origen.DIRECTA)).orElseThrow().estado());
        var otra = new Seccion(12, 1, "B", 2, 2);
        var impedimento = reglas.primero(pedir(inscrito, PROGRAMACION, otra, List.of(), 0, Origen.DIRECTA)).orElseThrow();
        assertEquals(EstadoSeccion.OTRA_SECCION, impedimento.estado());
        assertEquals("Ya estás en la sección A.", impedimento.motivo());
    }

    @Test
    void elCupoDependeDelOrigenDeLaSolicitud() {
        // Con fila, un pedido directo no puede saltársela, pero quien sale de la fila sí toma la vacante.
        var reservada = pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 2, Origen.DIRECTA);
        assertTrue(assertExcepcion(CupoNoDisponibleException.class, reservada).getMessage().contains("reservadas"));
        assertTrue(reglas.primero(pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 2, Origen.DESDE_ESPERA)).isEmpty());
        // Para entrar a la fila no se exige cupo.
        assertTrue(reglas.primero(pedir(NUEVO, CONSTRUCCION, LLENA, List.of(), 0, Origen.UNIRSE_A_ESPERA)).isEmpty());
    }

    @Test
    void laOfertaMuestraElImpedimentoQueNiSiquieraDejaEsperar() {
        // Llena y además excede créditos: la oferta muestra "excede" (no puede ni esperar); la matrícula, "sin cupo".
        var conCuatro = contexto(Set.of(), Map.of(), 4, List.of());
        var solicitud = pedir(conCuatro, CONSTRUCCION, LLENA, List.of(), 0, Origen.DIRECTA);
        assertEquals(EstadoSeccion.EXCEDE_CREDITOS, reglas.paraLaOferta(solicitud).orElseThrow().estado());
        assertEquals(EstadoSeccion.LLENA, reglas.primero(solicitud).orElseThrow().estado());
        assertEquals(EstadoSeccion.LLENA, reglas.paraLaOferta(pedir(NUEVO, CONSTRUCCION, LLENA, List.of(), 0, Origen.DIRECTA)).orElseThrow().estado());
    }

    @Test
    void elPlazoDeMatriculaLoDecideElCalendario() {
        var lima = ZoneId.of("America/Lima");
        var enero = Clock.fixed(LocalDate.of(2027, 1, 5).atStartOfDay(lima).toInstant(), lima);
        PlazoMatricula cerrada = ahora -> ahora.toLocalDate().isAfter(LocalDate.of(2026, 12, 11))
                ? Optional.of("La matrícula cerró el 2026-12-11.") : Optional.empty();
        var conPlazo = new ReglasMatricula(new DentroDelPlazo(cerrada, enero));
        assertEquals(7, conPlazo.cantidad());

        var directa = pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 0, Origen.DIRECTA);
        var impedimento = conPlazo.primero(directa).orElseThrow();
        assertEquals(EstadoSeccion.FUERA_DE_PLAZO, impedimento.estado());
        assertEquals("La matrícula cerró el 2026-12-11.", impedimento.motivo());
        // Quien pidió a tiempo y estaba en la fila sí recibe su vacante después del cierre.
        assertTrue(conPlazo.primero(pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 0, Origen.DESDE_ESPERA)).isEmpty());
        // La coordinación puede matricular con la matrícula cerrada...
        assertTrue(conPlazo.primero(pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 0, Origen.POR_COORDINACION)).isEmpty());
        // ...pero no saltarse la lista de espera ni el cupo.
        assertEquals(EstadoSeccion.LLENA, conPlazo.primero(pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 2, Origen.POR_COORDINACION))
                .orElseThrow().estado());

        var noviembre = Clock.fixed(LocalDate.of(2026, 11, 20).atStartOfDay(lima).toInstant(), lima);
        assertTrue(new ReglasMatricula(new DentroDelPlazo(cerrada, noviembre)).primero(directa).isEmpty());
    }

    private <T extends MatriculaRechazadaException> T assertExcepcion(Class<T> tipo, Solicitud solicitud) {
        return assertThrows(tipo, () -> reglas.exigir(solicitud));
    }
}
