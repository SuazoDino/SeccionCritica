package pe.uni.seccioncritica.service;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.toMap;
import static java.util.stream.Collectors.toSet;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.Curso;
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

    public MatriculaService(EstudianteRepository estudiantes, CursoRepository cursos,
                            SeccionRepository secciones, MatriculaRepository matriculas,
                            EsperaRepository esperas, HistorialRepository historial,
                            MatriculaCommandService comandos, VerificacionAcademicaService verificacion) {
        this.estudiantes = estudiantes;
        this.cursos = cursos;
        this.secciones = secciones;
        this.matriculas = matriculas;
        this.esperas = esperas;
        this.historial = historial;
        this.comandos = comandos;
        this.verificacion = verificacion;
    }

    public List<Estudiante> estudiantes() { return estudiantes.listar(); }

    public Estudiante estudiante(long id) {
        return estudiantes.buscar(id).orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", id));
    }

    /**
     * Oferta del estudiante con el estado de cada sección ya evaluado: el estudiante ve antes de hacer clic
     * si puede matricularse y, si no, por qué. La matrícula vuelve a validar todo al confirmar.
     */
    @Transactional(readOnly = true)
    public List<CursoOferta> oferta(long estudianteId) {
        var estudiante = estudiante(estudianteId);
        var habilitados = cursos.habilitadosPara(estudianteId);
        var seccionesPorCurso = secciones.deCursos(habilitados.stream().map(Curso::id).toList())
                .stream().collect(groupingBy(Seccion::cursoId));
        var sesionesPorSeccion = secciones.sesiones(seccionesPorCurso.values().stream()
                        .flatMap(List::stream).map(Seccion::id).toList())
                .stream().collect(groupingBy(Sesion::seccionId));
        var enEspera = esperas.cantidades();
        var posiciones = esperas.posiciones(estudianteId);
        var inscritas = matriculas.inscripciones(estudianteId);
        var contexto = new ContextoOferta(estudiante.maxCreditos() - matriculas.creditos(estudianteId),
                inscritas.stream().map(Inscripcion::seccionId).collect(toSet()),
                inscritas.stream().collect(toMap(Inscripcion::codigo, Inscripcion::seccion)),
                matriculas.agenda(estudianteId));
        return habilitados.stream().filter(c -> seccionesPorCurso.containsKey(c.id()))
                .map(c -> new CursoOferta(c, seccionesPorCurso.get(c.id()).stream()
                        .map(s -> evaluar(c, s, sesionesPorSeccion.getOrDefault(s.id(), List.of()),
                                enEspera.getOrDefault(s.id(), 0), posiciones.get(s.id()), contexto))
                        .toList())).toList();
    }

    /** Lo que el estado de cada sección necesita saber del estudiante. */
    private record ContextoOferta(int creditosLibres, Set<Long> seccionesInscritas,
                                  Map<String, String> seccionPorCurso, List<EventoAgenda> agenda) {
    }

    /** Mismo orden que las reglas de la matrícula: el primer impedimento es el que se muestra. */
    private static SeccionOferta evaluar(Curso curso, Seccion seccion, List<Sesion> sesiones, int enEspera,
                                         Integer posicion, ContextoOferta ctx) {
        EstadoSeccion estado;
        String motivo = null;
        if (ctx.seccionesInscritas().contains(seccion.id())) {
            estado = EstadoSeccion.MATRICULADO;
        } else if (ctx.seccionPorCurso().containsKey(curso.codigo())) {
            estado = EstadoSeccion.OTRA_SECCION;
            motivo = "Ya estás en la sección " + ctx.seccionPorCurso().get(curso.codigo()) + ".";
        } else if (posicion != null) {
            estado = EstadoSeccion.EN_ESPERA;
        } else if (curso.creditos() > ctx.creditosLibres()) {
            estado = EstadoSeccion.EXCEDE_CREDITOS;
            motivo = "Necesitas " + curso.creditos() + " créditos y te quedan " + Math.max(0, ctx.creditosLibres()) + ".";
        } else {
            var cruce = sesiones.stream().flatMap(n -> ctx.agenda().stream().filter(n::cruzaPracticaCon)).findFirst();
            if (cruce.isPresent()) {
                estado = EstadoSeccion.CRUCE;
                motivo = "Su práctica cruza con la de " + cruce.get().curso() + " (" + cruce.get().horario() + ").";
            } else {
                boolean abierta = !seccion.agotada() && enEspera == 0;
                estado = abierta ? EstadoSeccion.DISPONIBLE : EstadoSeccion.LLENA;
            }
        }
        return new SeccionOferta(seccion, sesiones, enEspera, posicion, estado, motivo);
    }

    public List<Inscripcion> inscripciones(long estudianteId) { return matriculas.inscripciones(estudianteId); }
    public List<EventoAgenda> agenda(long estudianteId) { return matriculas.agenda(estudianteId); }
    public int creditos(long estudianteId) { return matriculas.creditos(estudianteId); }
    public List<Movimiento> historial(long estudianteId) { return historial.deEstudiante(estudianteId); }

    /** Pre: identificadores positivos. Se valida antes de consultar al servicio externo. */
    public void matricular(long estudianteId, long seccionId) {
        requerirId("el estudiante", estudianteId);
        requerirId("la sección", seccionId);
        try {
            verificacion.verificar(estudianteId);
            comandos.matricular(estudianteId, seccionId);
        } catch (MatriculaRechazadaException e) {
            log.warn("evento=matricula_rechazada estudianteId={} seccionId={} regla={} motivo={}",
                    estudianteId, seccionId, e.getClass().getSimpleName(), e.getMessage());
            throw e;
        }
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
