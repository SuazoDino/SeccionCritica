package pe.uni.seccioncritica.service;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.CreditosExcedidosException;
import pe.uni.seccioncritica.exception.CruceDeHorarioException;
import pe.uni.seccioncritica.exception.CupoNoDisponibleException;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.exception.PrerrequisitoNoCumplidoException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.EventoAgenda;
import pe.uni.seccioncritica.model.Movimiento.Accion;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.Sesion;
import pe.uni.seccioncritica.repository.CursoRepository;
import pe.uni.seccioncritica.repository.EsperaRepository;
import pe.uni.seccioncritica.repository.EstudianteRepository;
import pe.uni.seccioncritica.repository.HistorialRepository;
import pe.uni.seccioncritica.repository.MatriculaRepository;
import pe.uni.seccioncritica.repository.SeccionRepository;

/** Ejecuta los comandos dentro de una transacción, después de la verificación externa. */
@Service
class MatriculaCommandService {
    private static final Logger log = LoggerFactory.getLogger(MatriculaCommandService.class);
    static final int CUPO_MAXIMO_PERMITIDO = 500;

    private final EstudianteRepository estudiantes;
    private final CursoRepository cursos;
    private final SeccionRepository secciones;
    private final MatriculaRepository matriculas;
    private final EsperaRepository esperas;
    private final HistorialRepository historial;

    MatriculaCommandService(EstudianteRepository estudiantes, CursoRepository cursos, SeccionRepository secciones,
                            MatriculaRepository matriculas, EsperaRepository esperas, HistorialRepository historial) {
        this.estudiantes = estudiantes;
        this.cursos = cursos;
        this.secciones = secciones;
        this.matriculas = matriculas;
        this.esperas = esperas;
        this.historial = historial;
    }

    /**
     * Contrato de matrícula.
     * <ul>
     *   <li><b>Pre:</b> el estudiante y la sección existen; la verificación académica externa ya aprobó.</li>
     *   <li><b>Post (éxito):</b> existe una única matrícula estudiante–sección, el cupo disponible bajó en 1,
     *       el estudiante dejó de esperar en las secciones de ese curso y el historial lo registra.</li>
     *   <li><b>Post (rechazo):</b> se lanza una {@link MatriculaRechazadaException} y la transacción se revierte:
     *       ni matrícula ni cupo cambian.</li>
     *   <li><b>Invariantes:</b> {@code 0 <= cupo_disponible <= cupo_maximo}; créditos del estudiante
     *       {@code <= max_creditos}; sin cruces práctica–práctica. Se preservan porque estudiante y sección
     *       se bloquean en ese orden con {@code SELECT ... FOR UPDATE}.</li>
     *   <li><b>Lista de espera:</b> si la sección tiene estudiantes esperando, sus vacantes son de ellos;
     *       nadie se matricula directo saltándose la fila.</li>
     * </ul>
     */
    @Transactional(timeout = 10)
    void matricular(long estudianteId, long seccionId) {
        var estudiante = bloquearEstudiante(estudianteId);
        var seccion = secciones.bloquear(seccionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
        var curso = curso(seccion);
        verificarReglas(estudiante, seccion, curso);
        if (esperas.hayEspera(seccionId))
            throw new CupoNoDisponibleException(
                    "Las vacantes de esta sección están reservadas para su lista de espera. Únete a la fila.");
        inscribir(estudianteId, seccion, curso, Accion.MATRICULA, null);
    }

    /**
     * Contrato de retiro.
     * <ul>
     *   <li><b>Pre:</b> el estudiante y la sección existen y hay una matrícula activa para el par.</li>
     *   <li><b>Post (éxito):</b> la matrícula ya no existe y el cupo subió en 1; si hay lista de espera, la
     *       vacante pasa al primero que cumpla las reglas (ver {@link #asignarDesdeEspera(long)}).</li>
     *   <li><b>Post (rechazo):</b> un retiro repetido se rechaza sin liberar otro cupo.</li>
     * </ul>
     * @return estudiantes que recibieron la vacante desde la lista de espera
     */
    @Transactional(timeout = 10)
    List<Long> retirar(long estudianteId, long seccionId) {
        bloquearEstudiante(estudianteId);
        secciones.bloquear(seccionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
        if (!matriculas.eliminar(estudianteId, seccionId))
            throw new MatriculaRechazadaException("La matrícula ya no está activa; no se liberó otro cupo.");
        secciones.ajustarCupo(seccionId, +1);
        historial.registrar(estudianteId, seccionId, Accion.RETIRO, null);
        return asignarDesdeEspera(seccionId);
    }

    /**
     * Entrar a la lista de espera de una sección llena. Se exigen ya las reglas que no dependen del cupo
     * (prerrequisito, créditos, horario) para que nadie espere una vacante que luego no podría tomar.
     */
    @Transactional(timeout = 10)
    void unirseEspera(long estudianteId, long seccionId) {
        var estudiante = bloquearEstudiante(estudianteId);
        var seccion = secciones.buscar(seccionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
        var curso = curso(seccion);
        if (!seccion.agotada() && !esperas.hayEspera(seccionId))
            throw new MatriculaRechazadaException("La sección tiene vacantes: matricúlate directamente.");
        if (esperas.esperaEnCurso(estudianteId, curso.id()))
            throw new MatriculaRechazadaException("Ya estás en la lista de espera de este curso.");
        verificarReglasSinCupo(estudiante, seccion, curso);
        esperas.unir(estudianteId, seccionId);
        historial.registrar(estudianteId, seccionId, Accion.ESPERA, null);
    }

    @Transactional(timeout = 10)
    void salirEspera(long estudianteId, long seccionId) {
        bloquearEstudiante(estudianteId);
        if (!esperas.quitar(estudianteId, seccionId))
            throw new MatriculaRechazadaException("No estabas en la lista de espera de esta sección.");
        historial.registrar(estudianteId, seccionId, Accion.SALIDA_ESPERA, null);
    }

    /**
     * Cambio de cupo máximo por el administrador. No puede quedar por debajo de las vacantes ya ocupadas.
     * Si aumenta, las vacantes nuevas se asignan a la lista de espera.
     * @return estudiantes que recibieron una vacante
     */
    @Transactional(timeout = 10)
    List<Long> cambiarCupo(long seccionId, int cupoMaximo) {
        var seccion = secciones.bloquear(seccionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
        int ocupados = seccion.cupoMaximo() - seccion.cupoDisponible();
        if (cupoMaximo < 1 || cupoMaximo > CUPO_MAXIMO_PERMITIDO)
            throw new DatosInvalidosException("El cupo debe estar entre 1 y " + CUPO_MAXIMO_PERMITIDO + ".");
        if (cupoMaximo < ocupados)
            throw new DatosInvalidosException("La sección ya tiene " + ocupados
                    + " matriculados: el cupo no puede ser menor.");
        secciones.cambiarCupoMaximo(seccionId, cupoMaximo);
        return asignarDesdeEspera(seccionId);
    }

    /** Barrido periódico: asigna las vacantes que quedaron reservadas porque el candidato estaba ocupado. */
    @Transactional(timeout = 10)
    List<Long> atenderEspera(long seccionId) {
        secciones.bloquear(seccionId).orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
        return asignarDesdeEspera(seccionId);
    }

    /**
     * Entrega las vacantes libres de la sección, en orden de llegada. Quien ya no cumple una regla (por
     * ejemplo, se matriculó en otro curso y ahora excede sus créditos) sale de la fila y el historial anota
     * el motivo.
     * <p>
     * <b>Sin interbloqueos por diseño.</b> Todas las operaciones bloquean en el orden estudiante → sección.
     * Aquí la sección ya está bloqueada, así que el candidato se bloquea con {@code SKIP LOCKED}: si en ese
     * instante está ocupado en otra operación, no se le espera. La vacante queda reservada para la fila
     * (nadie puede tomarla directo) y la asigna el barrido periódico. Como ninguna transacción espera en
     * el orden inverso, no puede formarse un ciclo de esperas.
     */
    private List<Long> asignarDesdeEspera(long seccionId) {
        var asignados = new ArrayList<Long>();
        while (true) {
            var seccion = secciones.bloquear(seccionId).orElseThrow();
            if (seccion.agotada()) break;
            var siguiente = esperas.primero(seccionId);
            if (siguiente.isEmpty()) break;
            long candidato = siguiente.get();
            var libre = estudiantes.bloquearSiLibre(candidato);
            if (libre.isEmpty()) {
                log.info("evento=vacante_reservada_para_espera seccionId={} candidatoOcupado={}", seccionId, candidato);
                break;
            }
            var estudiante = libre.get();
            esperas.quitar(candidato, seccionId);
            var curso = curso(seccion);
            try {
                verificarReglas(estudiante, seccion, curso);
                inscribir(candidato, seccion, curso, Accion.ASIGNADA, null);
                asignados.add(candidato);
                log.info("evento=vacante_asignada_desde_espera estudianteId={} seccionId={}", candidato, seccionId);
            } catch (MatriculaRechazadaException e) {
                historial.registrar(candidato, seccionId, Accion.DESCARTADA, e.getMessage());
                log.info("evento=espera_descartada estudianteId={} seccionId={} motivo={}",
                        candidato, seccionId, e.getMessage());
            }
        }
        return asignados;
    }

    private void inscribir(long estudianteId, Seccion seccion, Curso curso, String accion, String detalle) {
        matriculas.registrar(estudianteId, seccion.id());
        secciones.ajustarCupo(seccion.id(), -1);
        esperas.quitarDelCurso(estudianteId, curso.id());
        historial.registrar(estudianteId, seccion.id(), accion, detalle);
    }

    /** Reglas en el orden de v1.0: el primer motivo de rechazo es el que ve el estudiante. */
    private void verificarReglas(Estudiante estudiante, Seccion seccion, Curso curso) {
        verificarNoCursado(estudiante, curso);
        if (seccion.agotada()) throw new CupoNoDisponibleException();
        verificarReglasAcademicas(estudiante, seccion, curso);
    }

    private void verificarReglasSinCupo(Estudiante estudiante, Seccion seccion, Curso curso) {
        verificarNoCursado(estudiante, curso);
        verificarReglasAcademicas(estudiante, seccion, curso);
    }

    private void verificarNoCursado(Estudiante estudiante, Curso curso) {
        if (estudiantes.aprobo(estudiante.id(), curso.id()))
            throw new MatriculaRechazadaException("Ya aprobaste este curso; no puedes volver a matricularte.");
        if (matriculas.matriculadoEnCurso(estudiante.id(), curso.id()))
            throw new MatriculaRechazadaException("Ya estás matriculado en una sección de este curso.");
    }

    private void verificarReglasAcademicas(Estudiante estudiante, Seccion seccion, Curso curso) {
        long id = estudiante.id();
        if (curso.tienePrerrequisito() && !estudiantes.aprobo(id, curso.prerrequisito()))
            throw new PrerrequisitoNoCumplidoException();
        if (matriculas.creditos(id) + curso.creditos() > estudiante.maxCreditos())
            throw new CreditosExcedidosException();
        validarHorario(curso, secciones.sesiones(seccion.id()), matriculas.agenda(id));
    }

    private Estudiante bloquearEstudiante(long estudianteId) {
        return estudiantes.bloquear(estudianteId)
                .orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", estudianteId));
    }

    private Curso curso(Seccion seccion) {
        return cursos.buscar(seccion.cursoId())
                .orElseThrow(() -> new RecursoNoEncontradoException("el curso", seccion.cursoId()));
    }

    private static void validarHorario(Curso curso, List<Sesion> nuevas, List<EventoAgenda> actuales) {
        for (var nueva : nuevas)
            for (var actual : actuales)
                if (nueva.cruzaPracticaCon(actual))
                    throw new CruceDeHorarioException(curso.nombre(), actual.curso(), nueva, actual);
    }
}
