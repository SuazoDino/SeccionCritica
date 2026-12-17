package pe.uni.seccioncritica.service;

import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.Movimiento.Accion;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.repository.EsperaRepository;
import pe.uni.seccioncritica.repository.EstudianteRepository;
import pe.uni.seccioncritica.repository.HistorialRepository;
import pe.uni.seccioncritica.repository.MatriculaRepository;
import pe.uni.seccioncritica.repository.SeccionRepository;
import pe.uni.seccioncritica.service.reglas.ReglasMatricula;
import pe.uni.seccioncritica.service.reglas.Solicitud.Origen;
import pe.uni.seccioncritica.service.reglas.Solicitudes;

/** Ejecuta los comandos dentro de una transacción, después de la verificación externa. */
@Service
class MatriculaCommandService {
    private static final Logger log = LoggerFactory.getLogger(MatriculaCommandService.class);
    static final int CUPO_MAXIMO_PERMITIDO = 500;
    /** Detalle del historial cuando la matrícula o el retiro los hace la coordinación. */
    static final String POR_COORDINACION = "Por la coordinación académica";

    private final EstudianteRepository estudiantes;
    private final SeccionRepository secciones;
    private final MatriculaRepository matriculas;
    private final EsperaRepository esperas;
    private final HistorialRepository historial;
    private final ReglasMatricula reglas;
    private final Solicitudes solicitudes;

    MatriculaCommandService(EstudianteRepository estudiantes, SeccionRepository secciones,
                            MatriculaRepository matriculas, EsperaRepository esperas, HistorialRepository historial,
                            ReglasMatricula reglas, Solicitudes solicitudes) {
        this.estudiantes = estudiantes;
        this.secciones = secciones;
        this.matriculas = matriculas;
        this.esperas = esperas;
        this.historial = historial;
        this.reglas = reglas;
        this.solicitudes = solicitudes;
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
        matricular(estudianteId, seccionId, Origen.DIRECTA, null);
    }

    /**
     * Matrícula excepcional de la coordinación: el mismo contrato que {@link #matricular(long, long)}, pero vale
     * con la matrícula cerrada. Cupo, lista de espera, prerrequisito, créditos y cruces se exigen igual.
     */
    @Transactional(timeout = 10)
    void matricularPorCoordinacion(long estudianteId, long seccionId) {
        matricular(estudianteId, seccionId, Origen.POR_COORDINACION, POR_COORDINACION);
    }

    private void matricular(long estudianteId, long seccionId, Origen origen, String detalle) {
        var estudiante = bloquearEstudiante(estudianteId);
        var seccion = bloquearOfrecida(seccionId);
        var solicitud = solicitudes.de(solicitudes.contexto(estudiante), seccion, origen);
        reglas.exigir(solicitud);
        inscribir(estudianteId, seccion, solicitud.curso(), Accion.MATRICULA, detalle);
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
        return retirar(estudianteId, seccionId, null);
    }

    /** Retiro hecho por la coordinación: el mismo contrato; el historial anota quién lo hizo. */
    @Transactional(timeout = 10)
    List<Long> retirarPorCoordinacion(long estudianteId, long seccionId) {
        return retirar(estudianteId, seccionId, POR_COORDINACION);
    }

    private List<Long> retirar(long estudianteId, long seccionId, String detalle) {
        bloquearEstudiante(estudianteId);
        secciones.bloquear(seccionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
        if (!matriculas.eliminar(estudianteId, seccionId))
            throw new MatriculaRechazadaException("La matrícula ya no está activa; no se liberó otro cupo.");
        secciones.ajustarCupo(seccionId, +1);
        historial.registrar(estudianteId, seccionId, Accion.RETIRO, detalle);
        return asignarDesdeEspera(seccionId);
    }

    /**
     * Contrato del cambio de sección: pasar de {@code desde} a {@code hacia}, del mismo curso, sin perder la vacante.
     * <ul>
     *   <li><b>Pre:</b> el estudiante está matriculado en {@code desde}; {@code hacia} es otra sección activa del
     *       mismo curso.</li>
     *   <li><b>Post (éxito):</b> está matriculado en {@code hacia} y ya no en {@code desde}; el cupo de {@code hacia}
     *       bajó en 1 y el de {@code desde} subió en 1, y esa vacante pasa a su lista de espera si la hay.</li>
     *   <li><b>Post (rechazo):</b> no cambia nada: el estudiante conserva su sección y su vacante.</li>
     *   <li><b>Reglas:</b> las mismas de una matrícula nueva (plazo, cupo y fila, cruces) evaluadas como si ya no
     *       estuviera en el curso, así su propia sección no cuenta como cruce ni como "ya matriculado".</li>
     *   <li><b>Sin interbloqueos:</b> se bloquea al estudiante y después las dos secciones en orden de id. Todas las
     *       demás operaciones bloquean estudiante → una sección, así que el orden sigue siendo total.</li>
     * </ul>
     * Retirarse y matricularse por separado dejaría un instante en el que otro estudiante podría tomar la vacante
     * de {@code hacia}, o la de {@code desde}, y quedarse sin ninguna: aquí todo pasa en una transacción.
     * @return estudiantes que recibieron la vacante liberada en {@code desde} desde su lista de espera
     */
    @Transactional(timeout = 10)
    List<Long> cambiarSeccion(long estudianteId, long desde, long hacia) {
        var estudiante = bloquearEstudiante(estudianteId);
        if (desde == hacia) throw new MatriculaRechazadaException("Ya estás en esa sección.");
        var primera = secciones.bloquear(Math.min(desde, hacia));
        var segunda = secciones.bloquear(Math.max(desde, hacia));
        var origen = (desde < hacia ? primera : segunda)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", desde));
        var destino = (desde < hacia ? segunda : primera)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", hacia));
        if (origen.cursoId() != destino.cursoId())
            throw new MatriculaRechazadaException("Solo puedes cambiarte a otra sección del mismo curso.");
        if (!secciones.ofrecida(hacia))
            throw new MatriculaRechazadaException("Esta sección ya no se ofrece en el período.");
        var contexto = solicitudes.contexto(estudiante);
        var actual = contexto.inscripcionPorCurso().get(origen.cursoId());
        if (actual == null || actual.seccionId() != desde)
            throw new MatriculaRechazadaException("Ya no estás matriculado en la sección " + origen.nombre() + ".");
        var solicitud = solicitudes.de(contexto.sinCurso(origen.cursoId()), destino, Origen.DIRECTA);
        reglas.exigir(solicitud);
        matriculas.eliminar(estudianteId, desde);
        secciones.ajustarCupo(desde, +1);
        inscribir(estudianteId, destino, solicitud.curso(), Accion.CAMBIO, "Desde la sección " + origen.nombre());
        return asignarDesdeEspera(desde);
    }

    /**
     * Entrar a la lista de espera de una sección llena. Se exigen ya las reglas que no dependen del cupo
     * (prerrequisito, créditos, horario) para que nadie espere una vacante que luego no podría tomar.
     */
    @Transactional(timeout = 10)
    void unirseEspera(long estudianteId, long seccionId) {
        var estudiante = bloquearEstudiante(estudianteId);
        var seccion = bloquearOfrecida(seccionId);
        if (!seccion.agotada() && !esperas.hayEspera(seccionId))
            throw new MatriculaRechazadaException("La sección tiene vacantes: matricúlate directamente.");
        if (esperas.esperaEnCurso(estudianteId, seccion.cursoId()))
            throw new MatriculaRechazadaException("Ya estás en la lista de espera de este curso.");
        reglas.exigir(solicitudes.de(solicitudes.contexto(estudiante), seccion, Origen.UNIRSE_A_ESPERA));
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
            esperas.quitar(candidato, seccionId);
            var solicitud = solicitudes.de(solicitudes.contexto(libre.get()), seccion, Origen.DESDE_ESPERA);
            try {
                reglas.exigir(solicitud);
                inscribir(candidato, seccion, solicitud.curso(), Accion.ASIGNADA, null);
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

    /**
     * Bloquea al estudiante (siempre antes que la sección). Un estudiante desactivado no puede matricularse,
     * esperar ni retirarse: se desactiva solo sin matrículas ni esperas, así que no tiene nada que retirar.
     */
    private Estudiante bloquearEstudiante(long estudianteId) {
        var estudiante = estudiantes.bloquear(estudianteId)
                .orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", estudianteId));
        if (!estudiantes.activo(estudianteId))
            throw new MatriculaRechazadaException("La cuenta del estudiante está desactivada.");
        return estudiante;
    }

    /**
     * Bloquea la sección y exige que ella y su curso sigan activos. La desactivación también bloquea la sección,
     * así que nadie se matricula ni entra a la fila de una sección que se está desactivando.
     */
    private Seccion bloquearOfrecida(long seccionId) {
        var seccion = secciones.bloquear(seccionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
        if (!secciones.ofrecida(seccionId))
            throw new MatriculaRechazadaException("Esta sección ya no se ofrece en el período.");
        return seccion;
    }
}
