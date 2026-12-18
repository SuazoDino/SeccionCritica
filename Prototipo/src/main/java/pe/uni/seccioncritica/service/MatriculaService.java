package pe.uni.seccioncritica.service;

import static java.util.stream.Collectors.groupingBy;

import io.micrometer.core.instrument.Timer;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.Avance;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.CursoNoHabilitado;
import pe.uni.seccioncritica.model.CursoOferta;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.EstadoSeccion;
import pe.uni.seccioncritica.model.EventoAgenda;
import pe.uni.seccioncritica.model.Inscripcion;
import pe.uni.seccioncritica.model.Movimiento;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.SeccionOferta;
import pe.uni.seccioncritica.model.Sesion;
import pe.uni.seccioncritica.repository.CursoRepository;
import pe.uni.seccioncritica.repository.EsperaRepository;
import pe.uni.seccioncritica.repository.EstudianteRepository;
import pe.uni.seccioncritica.repository.HistorialRepository;
import pe.uni.seccioncritica.repository.MatriculaRepository;
import pe.uni.seccioncritica.repository.SeccionRepository;
import pe.uni.seccioncritica.service.reglas.ReglasMatricula;
import pe.uni.seccioncritica.service.reglas.Solicitud;
import pe.uni.seccioncritica.service.reglas.Solicitudes;

@Service
public class MatriculaService {
    private static final Logger log = LoggerFactory.getLogger(MatriculaService.class);
    private final EstudianteRepository estudiantes;
    private final CursoRepository cursos;
    private final SeccionRepository secciones;
    private final MatriculaRepository matriculas;
    private final EsperaRepository esperas;
    private final HistorialRepository historial;
    private final MatriculaCommandService comandos;
    private final VerificacionAcademicaService verificacion;
    private final ReglasMatricula reglas;
    private final Solicitudes solicitudes;

    public MatriculaService(EstudianteRepository estudiantes, CursoRepository cursos,
                            SeccionRepository secciones, MatriculaRepository matriculas,
                            EsperaRepository esperas, HistorialRepository historial,
                            MatriculaCommandService comandos, VerificacionAcademicaService verificacion,
                            ReglasMatricula reglas, Solicitudes solicitudes) {
        this.estudiantes = estudiantes;
        this.cursos = cursos;
        this.secciones = secciones;
        this.matriculas = matriculas;
        this.esperas = esperas;
        this.historial = historial;
        this.comandos = comandos;
        this.verificacion = verificacion;
        this.reglas = reglas;
        this.solicitudes = solicitudes;
    }

    public List<Estudiante> estudiantes() { return estudiantes.listar(); }

    public Estudiante estudiante(long id) {
        return estudiantes.buscar(id).orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", id));
    }

    /**
     * Oferta del estudiante con el estado de cada sección ya evaluado por las mismas reglas que la matrícula
     * ({@link ReglasMatricula}): el estudiante ve antes de hacer clic si puede matricularse y, si no, por qué.
     */
    @Transactional(readOnly = true)
    public List<CursoOferta> oferta(long estudianteId) {
        var contexto = solicitudes.contexto(estudiante(estudianteId));
        var habilitados = cursos.habilitadosPara(estudianteId);
        var seccionesPorCurso = secciones.deCursos(habilitados.stream().map(Curso::id).toList())
                .stream().collect(groupingBy(Seccion::cursoId));
        var sesionesPorSeccion = secciones.sesiones(seccionesPorCurso.values().stream()
                        .flatMap(List::stream).map(Seccion::id).toList())
                .stream().collect(groupingBy(Sesion::seccionId));
        var enEspera = esperas.cantidades();
        var posiciones = esperas.posiciones(estudianteId);
        return habilitados.stream().filter(c -> seccionesPorCurso.containsKey(c.id()))
                .map(c -> new CursoOferta(c, seccionesPorCurso.get(c.id()).stream()
                        .map(s -> evaluar(solicitudes.de(contexto, c, s, sesionesPorSeccion.getOrDefault(s.id(), List.of()),
                                enEspera.getOrDefault(s.id(), 0)), posiciones.get(s.id())))
                        .toList())).toList();
    }

    /**
     * Estado de la sección para el estudiante. Si ya espera en ella, eso prima sobre "llena" o "excede". Si está
     * matriculado en otra sección del curso, se evalúa si podría cambiarse a esta.
     */
    private SeccionOferta evaluar(Solicitud solicitud, Integer posicion) {
        var impedimento = reglas.paraLaOferta(solicitud);
        if (impedimento.isPresent() && impedimento.get().estado() == EstadoSeccion.OTRA_SECCION)
            return evaluarCambio(solicitud, impedimento.get().motivo());
        boolean yaEnElCurso = impedimento.map(i -> i.estado() == EstadoSeccion.MATRICULADO
                || i.estado() == EstadoSeccion.OTRA_SECCION || i.estado() == EstadoSeccion.YA_APROBADO).orElse(false);
        EstadoSeccion estado;
        String motivo = null;
        if (posicion != null && !yaEnElCurso) {
            estado = EstadoSeccion.EN_ESPERA;
        } else if (impedimento.isPresent()) {
            estado = impedimento.get().estado();
            motivo = impedimento.get().motivo();
        } else {
            estado = EstadoSeccion.DISPONIBLE;
        }
        return new SeccionOferta(solicitud.seccion(), solicitud.sesiones(), solicitud.enEspera(), posicion, estado, motivo);
    }

    /** Las mismas reglas del cambio de sección ({@code MatriculaCommandService#cambiarSeccion}), para la oferta. */
    private SeccionOferta evaluarCambio(Solicitud solicitud, String yaEsta) {
        var cambio = new Solicitud(solicitud.contexto().sinCurso(solicitud.curso().id()), solicitud.curso(),
                solicitud.seccion(), solicitud.sesiones(), solicitud.enEspera(), Solicitud.Origen.DIRECTA);
        var impedimento = reglas.paraLaOferta(cambio);
        if (impedimento.isEmpty())
            return new SeccionOferta(solicitud.seccion(), solicitud.sesiones(), solicitud.enEspera(), null,
                    EstadoSeccion.CAMBIO_POSIBLE, null);
        var motivo = impedimento.get().estado() == EstadoSeccion.LLENA
                ? yaEsta + " Esta no tiene vacantes libres para cambiarte."
                : yaEsta + " No puedes cambiarte: " + impedimento.get().motivo();
        return new SeccionOferta(solicitud.seccion(), solicitud.sesiones(), solicitud.enEspera(), null,
                EstadoSeccion.OTRA_SECCION, motivo);
    }

    /** Cursos de la oferta que el estudiante aún no puede llevar, con el motivo: así sabe por qué no aparecen. */
    public List<CursoNoHabilitado> noHabilitados(long estudianteId) { return cursos.noHabilitadosPara(estudianteId, true); }

    @Transactional(readOnly = true)
    public Avance avance(long estudianteId) {
        var inscripciones = matriculas.inscripciones(estudianteId);
        var enCurso = inscripciones.stream().map(Inscripcion::cursoId).toList();
        var porLlevar = cursos.habilitadosPara(estudianteId).stream().filter(c -> !enCurso.contains(c.id())).toList();
        return new Avance(cursos.aprobadosPor(estudianteId), inscripciones, porLlevar,
                cursos.noHabilitadosPara(estudianteId, false));
    }

    public List<Inscripcion> inscripciones(long estudianteId) { return matriculas.inscripciones(estudianteId); }
    public List<EventoAgenda> agenda(long estudianteId) { return matriculas.agenda(estudianteId); }
    public int creditos(long estudianteId) { return matriculas.creditos(estudianteId); }
    public List<Movimiento> historial(long estudianteId) { return historial.deEstudiante(estudianteId); }

    /** Pre: identificadores positivos. Se valida antes de consultar al servicio externo. */
    public void matricular(long estudianteId, long seccionId) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", seccionId);
        var cronometro = Timer.start();
        try {
            verificacion.verificar(estudianteId);
            comandos.matricular(estudianteId, seccionId);
        } catch (MatriculaRechazadaException e) {
            cronometro.stop(Metricas.matricula("rechazada", e.getClass().getSimpleName()));
            log.warn("evento=matricula_rechazada estudianteId={} seccionId={} regla={} motivo={}",
                    estudianteId, seccionId, e.getClass().getSimpleName(), e.getMessage());
            throw e;
        }
        cronometro.stop(Metricas.matricula("confirmada", "ninguno"));
        log.info("evento=matricula_confirmada estudianteId={} seccionId={}", estudianteId, seccionId);
    }

    public void retirar(long estudianteId, long seccionId) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", seccionId);
        List<Long> asignados;
        try {
            asignados = comandos.retirar(estudianteId, seccionId);
        } catch (MatriculaRechazadaException e) {
            log.warn("evento=retiro_rechazado estudianteId={} seccionId={} regla={} motivo={}",
                    estudianteId, seccionId, e.getClass().getSimpleName(), e.getMessage());
            throw e;
        }
        log.info("evento=retiro_confirmado estudianteId={} seccionId={} asignadosDesdeEspera={}",
                estudianteId, seccionId, asignados);
    }

    /**
     * Matrícula excepcional desde la ficha del alumno: pasa por la verificación académica y por las mismas
     * reglas y bloqueos que la del estudiante; solo no exige que la matrícula esté abierta.
     */
    public void matricularPorCoordinacion(long estudianteId, long seccionId) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", seccionId);
        verificacion.verificar(estudianteId);
        comandos.matricularPorCoordinacion(estudianteId, seccionId);
        log.info("evento=matricula_por_coordinacion estudianteId={} seccionId={}", estudianteId, seccionId);
    }

    public void retirarPorCoordinacion(long estudianteId, long seccionId) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", seccionId);
        var asignados = comandos.retirarPorCoordinacion(estudianteId, seccionId);
        log.info("evento=retiro_por_coordinacion estudianteId={} seccionId={} asignadosDesdeEspera={}",
                estudianteId, seccionId, asignados);
    }

    /** Cambio de sección atómico: o queda en la nueva sección, o conserva la que tenía. */
    public void cambiarSeccion(long estudianteId, long desde, long hacia) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", desde);
        requerirId("la sección", hacia);
        List<Long> asignados;
        try {
            verificacion.verificar(estudianteId);
            asignados = comandos.cambiarSeccion(estudianteId, desde, hacia);
        } catch (MatriculaRechazadaException e) {
            log.warn("evento=cambio_rechazado estudianteId={} desde={} hacia={} regla={} motivo={}",
                    estudianteId, desde, hacia, e.getClass().getSimpleName(), e.getMessage());
            throw e;
        }
        log.info("evento=cambio_confirmado estudianteId={} desde={} hacia={} asignadosDesdeEspera={}",
                estudianteId, desde, hacia, asignados);
    }

    /** La verificación académica externa se hace al entrar a la fila: la asignación posterior es automática. */
    public void unirseEspera(long estudianteId, long seccionId) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", seccionId);
        try {
            verificacion.verificar(estudianteId);
            comandos.unirseEspera(estudianteId, seccionId);
        } catch (MatriculaRechazadaException e) {
            log.warn("evento=espera_rechazada estudianteId={} seccionId={} motivo={}",
                    estudianteId, seccionId, e.getMessage());
            throw e;
        }
        log.info("evento=espera_registrada estudianteId={} seccionId={}", estudianteId, seccionId);
    }

    /**
     * Asigna las vacantes que quedaron reservadas para alguna lista de espera. Es seguro ejecutarlo en varias
     * instancias a la vez: cada sección se procesa con su fila bloqueada.
     * @return cantidad de vacantes asignadas
     */
    public int atenderListasDeEspera() {
        int asignadas = 0;
        for (long seccionId : secciones.conVacantesReservadas()) {
            var asignados = comandos.atenderEspera(seccionId);
            asignadas += asignados.size();
            if (!asignados.isEmpty())
                log.info("evento=barrido_espera seccionId={} asignados={}", seccionId, asignados);
        }
        return asignadas;
    }

    public void salirEspera(long estudianteId, long seccionId) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", seccionId);
        comandos.salirEspera(estudianteId, seccionId);
        log.info("evento=espera_abandonada estudianteId={} seccionId={}", estudianteId, seccionId);
    }

    /** Un identificador no positivo nunca existe en la base: se rechaza sin abrir transacción. */
    private static void requerirId(String recurso, long id) {
        if (id <= 0) throw new RecursoNoEncontradoException(recurso, id);
    }
}
