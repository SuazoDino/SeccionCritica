package pe.uni.seccioncritica.service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.AlumnoResumen;
import pe.uni.seccioncritica.model.Cuenta;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.CursoAdmin;
import pe.uni.seccioncritica.model.EdicionAlumno;
import pe.uni.seccioncritica.model.EdicionCurso;
import pe.uni.seccioncritica.model.EdicionSeccion;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.FichaAlumno;
import pe.uni.seccioncritica.model.NuevaSeccion;
import pe.uni.seccioncritica.model.NuevoAlumno;
import pe.uni.seccioncritica.model.NuevoCurso;
import pe.uni.seccioncritica.model.OcupacionSeccion;
import pe.uni.seccioncritica.model.RegistroBitacora.Objeto;
import pe.uni.seccioncritica.model.ResumenAdmin;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.Sesion;
import pe.uni.seccioncritica.model.TipoSesion;
import pe.uni.seccioncritica.repository.CuentaRepository;
import pe.uni.seccioncritica.repository.CursoRepository;
import pe.uni.seccioncritica.repository.EsperaRepository;
import pe.uni.seccioncritica.repository.EstudianteRepository;
import pe.uni.seccioncritica.repository.HistorialRepository;
import pe.uni.seccioncritica.repository.MatriculaRepository;
import pe.uni.seccioncritica.repository.SeccionRepository;

/**
 * Operaciones del panel de administración: oferta académica, cupos y alumnos.
 * <p>
 * Nada se borra: cursos, secciones y alumnos se <b>desactivan</b>, y solo cuando no tienen matriculados ni lista
 * de espera. Así el historial y las constancias siguen apuntando a filas que existen. La comprobación se hace con
 * las filas bloqueadas (las mismas que bloquea la matrícula), para que nadie se matricule mientras tanto.
 */
@Service
public class AdminService {
    private static final Logger log = LoggerFactory.getLogger(AdminService.class);
    private static final Pattern CODIGO = Pattern.compile("[A-Za-z0-9]{3,20}");
    private static final Pattern CORREO = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final Pattern HORA = Pattern.compile("([01]\\d|2[0-3]):([0-5]\\d)");
    /** La agenda cubre de 07:00 a 22:00, igual que el CHECK de la tabla sesion. */
    private static final int PRIMERA_HORA = 7 * 60;
    private static final int ULTIMA_HORA = 22 * 60;

    private final SeccionRepository secciones;
    private final CursoRepository cursos;
    private final EstudianteRepository estudiantes;
    private final CuentaRepository cuentas;
    private final MatriculaRepository matriculas;
    private final EsperaRepository esperas;
    private final HistorialRepository historial;
    private final MatriculaCommandService comandos;
    private final MatriculaService matricula;
    private final CuentaService cuentaService;
    private final Bitacora bitacora;

    /** Dominios permitidos para los correos de alumnos, separados por comas (por ejemplo uni.pe,gmail.com); vacío acepta cualquiera. */
    private final String dominioCorreo;

    public AdminService(SeccionRepository secciones, CursoRepository cursos, EstudianteRepository estudiantes,
                        CuentaRepository cuentas, MatriculaRepository matriculas, EsperaRepository esperas,
                        HistorialRepository historial, MatriculaCommandService comandos, MatriculaService matricula,
                        CuentaService cuentaService, Bitacora bitacora,
                        @Value("${seccioncritica.correo.dominio:}") String dominioCorreo) {
        this.dominioCorreo = dominioCorreo.strip().toLowerCase().replaceFirst("^@", "");
        this.secciones = secciones;
        this.cursos = cursos;
        this.estudiantes = estudiantes;
        this.cuentas = cuentas;
        this.matriculas = matriculas;
        this.esperas = esperas;
        this.historial = historial;
        this.comandos = comandos;
        this.matricula = matricula;
        this.cuentaService = cuentaService;
        this.bitacora = bitacora;
    }

    /** "SW301 A · Construcción de software": cómo se nombra una sección en mensajes y en la bitácora. */
    private String nombreSeccion(long seccionId) {
        var o = seccion(seccionId);
        return o.codigo() + " " + o.seccion() + " · " + o.curso();
    }

    private String nombreAlumno(long estudianteId) {
        return estudiantes.buscar(estudianteId).map(e -> e.codigo() + " · " + e.nombre())
                .orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", estudianteId));
    }

    public List<OcupacionSeccion> ocupacion() { return secciones.ocupacion(); }

    public ResumenAdmin resumen(List<OcupacionSeccion> ocupacion) {
        return new ResumenAdmin(estudiantes.listar().size(), matriculas.total(),
                (int) ocupacion.stream().filter(OcupacionSeccion::llena).count(),
                ocupacion.stream().mapToInt(OcupacionSeccion::enEspera).sum());
    }

    public OcupacionSeccion seccion(long id) {
        return secciones.ocupacion().stream().filter(o -> o.seccionId() == id).findFirst()
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", id));
    }

    public List<Sesion> sesiones(long seccionId) { return secciones.sesiones(seccionId); }
    public List<Estudiante> matriculados(long seccionId) { return matriculas.matriculadosEn(seccionId); }
    public List<Estudiante> enEspera(long seccionId) { return esperas.deSeccion(seccionId); }
    public List<Curso> cursos() { return cursos.listar(); }
    public List<CursoAdmin> cursosAdmin() { return cursos.listarAdmin(); }
    public List<AlumnoResumen> alumnos() { return estudiantes.resumenes(); }

    public CursoAdmin curso(long id) {
        return cursos.buscarAdmin(id).orElseThrow(() -> new RecursoNoEncontradoException("el curso", id));
    }

    // ---------------------------------------------------------------- cursos

    /**
     * El código no cambia. Los créditos tampoco si alguien ya está matriculado o esperando: cambiarían el límite
     * de créditos de esos alumnos sin que lo pidieran.
     */
    @Transactional
    public void editarCurso(long id, EdicionCurso datos) {
        var actual = curso(id);
        var nombre = nombre(datos.nombre(), "del curso");
        int creditos = rango(datos.creditos(), 1, 10, "Los créditos");
        var prerrequisito = datos.prerrequisito();
        if (prerrequisito != null) {
            if (prerrequisito == id) throw new DatosInvalidosException("Un curso no puede ser su propio prerrequisito.");
            if (cursos.buscar(prerrequisito).isEmpty()) throw new DatosInvalidosException("El prerrequisito elegido no existe.");
            if (formaCiclo(id, prerrequisito))
                throw new DatosInvalidosException("Ese prerrequisito formaría un ciclo: ya depende de este curso.");
        }
        var bloqueadas = secciones.bloquearDeCurso(id);
        if (creditos != actual.creditos() && ocupadas(bloqueadas.stream().map(Seccion::id).toList()))
            throw new DatosInvalidosException("El curso ya tiene alumnos matriculados o en espera: sus créditos no pueden cambiar.");
        cursos.actualizar(id, nombre, creditos, prerrequisito);
        bitacora.registrar(Objeto.CURSO, "Curso editado", actual.codigo() + " · " + nombre
                + (creditos != actual.creditos() ? " · créditos " + actual.creditos() + " → " + creditos : "")
                + (Objects.equals(prerrequisito, actual.prerrequisito()) ? "" : " · prerrequisito cambiado"));
        log.info("evento=curso_editado cursoId={}", id);
    }

    /** Sube por la cadena de prerrequisitos del candidato: si llega al curso, habría un ciclo. */
    private boolean formaCiclo(long cursoId, long prerrequisito) {
        var vistos = new HashSet<Long>();
        Long actual = prerrequisito;
        while (actual != null && vistos.add(actual)) {
            if (actual == cursoId) return true;
            actual = cursos.buscar(actual).map(Curso::prerrequisito).orElse(null);
        }
        return false;
    }

    /** Desactivar saca el curso y todas sus secciones de la oferta; activarlo las vuelve a mostrar. */
    @Transactional
    public void cambiarEstadoCurso(long id, boolean activo) {
        curso(id);
        var bloqueadas = secciones.bloquearDeCurso(id);
        if (!activo && ocupadas(bloqueadas.stream().map(Seccion::id).toList()))
            throw new DatosInvalidosException("El curso tiene alumnos matriculados o en espera: retíralos antes de desactivarlo.");
        cursos.cambiarActivo(id, activo);
        var curso = curso(id);
        bitacora.registrar(Objeto.CURSO, activo ? "Curso activado" : "Curso desactivado", curso.codigo() + " · " + curso.nombre());
        log.info("evento=curso_{} cursoId={}", activo ? "activado" : "desactivado", id);
    }

    /**
     * Para mostrar u ocultar el botón: nunca se usó (sin historia en ninguna sección, no es prerrequisito ni nadie
     * lo aprobó). {@link #eliminarCurso} lo vuelve a comprobar con las filas bloqueadas.
     */
    public boolean cursoEliminable(long id) {
        return !cursos.estaReferenciado(id) && secciones.idsDeCurso(id).stream().noneMatch(secciones::tieneHistoria);
    }

    /**
     * Borra un curso creado por error, con sus secciones y horarios. Si ya tiene historia solo se puede desactivar:
     * borrarlo dejaría historiales y constancias apuntando a la nada.
     */
    @Transactional
    public void eliminarCurso(long id) {
        var curso = curso(id);
        var bloqueadas = secciones.bloquearDeCurso(id);
        if (cursos.estaReferenciado(id))
            throw new DatosInvalidosException("No se puede eliminar: es prerrequisito de otro curso o algún alumno lo aprobó. Desactívalo.");
        if (bloqueadas.stream().anyMatch(s -> secciones.tieneHistoria(s.id())))
            throw new DatosInvalidosException("No se puede eliminar: tiene matrículas o historial. Desactívalo para sacarlo de la oferta.");
        bloqueadas.forEach(s -> secciones.eliminar(s.id()));
        cursos.eliminar(id);
        bitacora.registrar(Objeto.CURSO, "Curso eliminado", curso.codigo() + " · " + curso.nombre()
                + (bloqueadas.isEmpty() ? "" : " · con " + bloqueadas.size() + " sección(es)"));
        log.info("evento=curso_eliminado cursoId={} codigo={}", id, curso.codigo());
    }

    // ---------------------------------------------------------------- secciones

    /**
     * El nombre siempre se puede corregir. El horario solo si la sección está vacía: cambiarlo con alumnos dentro
     * podría crearles un cruce de prácticas que la matrícula nunca habría aceptado.
     */
    @Transactional
    public void editarSeccion(long id, EdicionSeccion datos) {
        var seccion = secciones.bloquear(id).orElseThrow(() -> new RecursoNoEncontradoException("la sección", id));
        var nombre = texto(datos.nombre(), 1, 30, "El nombre de la sección").toUpperCase();
        if (secciones.existeNombre(seccion.cursoId(), nombre, id))
            throw new DatosInvalidosException("El curso ya tiene una sección " + nombre + ".");
        var teoria = bloque(datos.teoriaDia(), datos.teoriaInicio(), datos.teoriaFin(), "La teoría");
        BloqueValidado practica = datos.practicaDia() == null ? null
                : bloque(datos.practicaDia(), datos.practicaInicio(), datos.practicaFin(), "La práctica");
        var nuevas = new ArrayList<String>();
        nuevas.add(clave(TipoSesion.TEORIA, teoria));
        if (practica != null) nuevas.add(clave(TipoSesion.PRACTICA, practica));
        var actuales = secciones.sesiones(id).stream()
                .map(x -> clave(x.tipo(), new BloqueValidado(x.dia(), x.inicio(), x.fin()))).toList();
        boolean cambiaHorario = !new HashSet<>(actuales).equals(new HashSet<>(nuevas));
        if (cambiaHorario && ocupadas(List.of(id)))
            throw new DatosInvalidosException("La sección tiene alumnos matriculados o en espera: su horario no puede cambiar.");
        secciones.renombrar(id, nombre, docente(datos.docente()));
        if (cambiaHorario) {
            secciones.borrarSesiones(id);
            secciones.crearSesion(id, TipoSesion.TEORIA, teoria.dia(), teoria.inicio(), teoria.fin());
            if (practica != null)
                secciones.crearSesion(id, TipoSesion.PRACTICA, practica.dia(), practica.inicio(), practica.fin());
        }
        bitacora.registrar(Objeto.SECCION, "Sección editada", nombreSeccion(id) + (cambiaHorario ? " · horario cambiado" : ""));
        log.info("evento=seccion_editada seccionId={} horarioCambiado={}", id, cambiaHorario);
    }

    /** Docente opcional: vacío queda sin docente; si se escribe, de 3 a 120 caracteres. */
    private static String docente(String texto) {
        if (texto == null || texto.isBlank()) return null;
        var limpio = texto.strip().replaceAll("\\s+", " ");
        if (limpio.length() < 3 || limpio.length() > 120)
            throw new DatosInvalidosException("El nombre del docente debe tener entre 3 y 120 caracteres.");
        return limpio;
    }

    private static String clave(TipoSesion tipo, BloqueValidado b) { return tipo + ":" + b.dia() + ":" + b.inicio() + ":" + b.fin(); }

    @Transactional
    public void cambiarEstadoSeccion(long id, boolean activa) {
        secciones.bloquear(id).orElseThrow(() -> new RecursoNoEncontradoException("la sección", id));
        if (!activa && ocupadas(List.of(id)))
            throw new DatosInvalidosException("La sección tiene alumnos matriculados o en espera: retíralos antes de desactivarla.");
        secciones.cambiarActivo(id, activa);
        bitacora.registrar(Objeto.SECCION, activa ? "Sección activada" : "Sección desactivada", nombreSeccion(id));
        log.info("evento=seccion_{} seccionId={}", activa ? "activada" : "desactivada", id);
    }

    public boolean seccionEliminable(long id) { return !secciones.tieneHistoria(id); }

    /** Borra una sección sin historia y su horario. @return el curso al que pertenecía */
    @Transactional
    public long eliminarSeccion(long id) {
        var seccion = secciones.bloquear(id).orElseThrow(() -> new RecursoNoEncontradoException("la sección", id));
        if (secciones.tieneHistoria(id))
            throw new DatosInvalidosException("No se puede eliminar: tiene matrículas, lista de espera o historial. Desactívala.");
        var nombre = nombreSeccion(id);
        secciones.eliminar(id);
        bitacora.registrar(Objeto.SECCION, "Sección eliminada", nombre);
        log.info("evento=seccion_eliminada seccionId={}", id);
        return seccion.cursoId();
    }

    /** Alguna de las secciones (ya bloqueadas) tiene matriculados o lista de espera. */
    private boolean ocupadas(List<Long> seccionIds) {
        return seccionIds.stream().anyMatch(s -> matriculas.enSeccion(s) > 0 || esperas.cantidad(s) > 0);
    }

    // ---------------------------------------------------------------- alumnos

    @Transactional(readOnly = true)
    public FichaAlumno ficha(long id) {
        var resumen = estudiantes.resumen(id).orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", id));
        var estudiante = estudiantes.buscar(id).orElseThrow();
        boolean bloqueada = cuentas.buscar(id).map(Cuenta::bloqueada).orElse(false);
        return new FichaAlumno(resumen, estudiante.carrera(), estudiante.ciclo(), bloqueada,
                matriculas.inscripciones(id), esperas.deEstudiante(id), historial.deEstudiante(id));
    }

    /**
     * Secciones activas de cursos que el alumno no tiene matriculados ni aprobados: lo que tiene sentido ofrecerle.
     * Las demás reglas (cupo, prerrequisito, créditos, cruces) las decide la matrícula al confirmar.
     */
    public List<OcupacionSeccion> opcionesDeMatricula(long id) {
        var descartados = new HashSet<String>();
        matriculas.inscripciones(id).forEach(i -> descartados.add(i.codigo()));
        estudiantes.aprobados(id).forEach(c -> cursos.buscar(c).ifPresent(curso -> descartados.add(curso.codigo())));
        return secciones.ocupacion().stream().filter(o -> o.activa() && !descartados.contains(o.codigo())).toList();
    }

    /**
     * El código no cambia: es el usuario de acceso. El máximo de créditos no puede quedar por debajo de lo ya
     * matriculado; se compara con el estudiante bloqueado, igual que la matrícula, para que no haya carrera.
     */
    @Transactional
    public void editarAlumno(long id, EdicionAlumno datos) {
        estudiantes.bloquear(id).orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", id));
        var nombre = nombre(datos.nombre(), "del alumno");
        int maxCreditos = rango(datos.maxCreditos(), 1, 30, "El máximo de créditos");
        var carrera = texto(datos.carrera(), 3, 80, "La carrera");
        int ciclo = rango(datos.ciclo(), 1, 12, "El ciclo");
        var correo = correo(datos.correo());
        int creditos = matriculas.creditos(id);
        if (maxCreditos < creditos)
            throw new DatosInvalidosException("El alumno ya tiene " + creditos + " créditos matriculados: el máximo no puede ser menor.");
        var cuenta = cuentas.buscar(id);
        if (cuenta.isPresent() && !Objects.equals(cuenta.get().correo(), correo)) {
            if (cuentas.existeCorreo(correo, id)) throw new DatosInvalidosException("Ese correo ya pertenece a otra cuenta.");
            cuentas.cambiarCorreo(id, correo);
            // Los enlaces ya enviados iban al correo anterior: dejan de servir.
            cuentas.anularRecuperaciones(id);
        }
        var antes = estudiantes.buscar(id).orElseThrow();
        estudiantes.actualizar(id, nombre, maxCreditos, carrera, ciclo);
        bitacora.registrar(Objeto.ALUMNO, "Alumno editado", antes.codigo() + " · " + nombre
                + (maxCreditos != antes.maxCreditos() ? " · máx. créditos " + antes.maxCreditos() + " → " + maxCreditos : "")
                + (cuenta.isPresent() && !Objects.equals(cuenta.get().correo(), correo) ? " · correo cambiado" : ""));
        log.info("evento=alumno_editado estudianteId={}", id);
    }

    /** Un alumno desactivado no puede iniciar sesión ni matricularse; sus enlaces pendientes se anulan. */
    @Transactional
    public void cambiarEstadoAlumno(long id, boolean activo) {
        estudiantes.bloquear(id).orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", id));
        if (!activo && (matriculas.delEstudiante(id) > 0 || esperas.delEstudiante(id) > 0))
            throw new DatosInvalidosException("El alumno tiene cursos matriculados o está en una lista de espera: retíralo antes de desactivarlo.");
        estudiantes.cambiarActivo(id, activo);
        if (!activo) cuentas.anularRecuperaciones(id);
        bitacora.registrar(Objeto.ALUMNO, activo ? "Alumno activado" : "Alumno desactivado", nombreAlumno(id));
        log.info("evento=alumno_{} estudianteId={}", activo ? "activado" : "desactivado", id);
    }

    public boolean alumnoEliminable(long id) { return !estudiantes.tieneHistoria(id); }

    /** Borra a un alumno registrado por error, con su cuenta. Si ya tiene historia solo se puede desactivar. */
    @Transactional
    public void eliminarAlumno(long id) {
        estudiantes.bloquear(id).orElseThrow(() -> new RecursoNoEncontradoException("el estudiante", id));
        if (estudiantes.tieneHistoria(id))
            throw new DatosInvalidosException("No se puede eliminar: tiene matrículas, historial o cursos aprobados. Desactívalo.");
        var nombre = nombreAlumno(id);
        estudiantes.eliminar(id);
        bitacora.registrar(Objeto.ALUMNO, "Alumno eliminado", nombre);
        log.info("evento=alumno_eliminado estudianteId={}", id);
    }

    /** Levanta el bloqueo por intentos fallidos antes de que venza solo. */
    @Transactional
    public void desbloquear(long id) {
        if (cuentas.buscar(id).isEmpty()) throw new RecursoNoEncontradoException("la cuenta", id);
        cuentas.desbloquear(id);
        bitacora.registrar(Objeto.ALUMNO, "Cuenta desbloqueada", nombreAlumno(id));
        log.info("evento=cuenta_desbloqueada estudianteId={}", id);
    }

    /**
     * Envía al correo del alumno un enlace para crear (cuenta pendiente) o cambiar su contraseña.
     * @return el correo, enmascarado, al que se envió
     */
    @Transactional
    public String reenviarEnlace(long id) {
        var cuenta = cuentas.buscar(id).orElseThrow(() -> new RecursoNoEncontradoException("la cuenta", id));
        if (!estudiantes.activo(id)) throw new DatosInvalidosException("El alumno está desactivado: actívalo primero.");
        cuentaService.solicitarRecuperacion(cuenta.codigo());
        bitacora.registrar(Objeto.ALUMNO, cuenta.activa() ? "Enlace de contraseña enviado" : "Enlace de activación enviado",
                nombreAlumno(id));
        log.info("evento=enlace_reenviado estudianteId={}", id);
        return cuenta.correoOculto();
    }

    /**
     * Matrícula excepcional: mismas reglas y bloqueos que la del alumno, aunque la matrícula esté cerrada.
     * La verificación académica externa no puede ir dentro de una transacción, así que la bitácora se escribe
     * al confirmarse la matrícula; el historial del alumno sí se escribe en la misma transacción.
     */
    public void matricular(long estudianteId, Long seccionId) {
        if (seccionId == null) throw new DatosInvalidosException("Elige la sección.");
        matricula.matricularPorCoordinacion(estudianteId, seccionId);
        bitacora.registrar(Objeto.MATRICULA, "Matrícula excepcional", nombreAlumno(estudianteId) + " en " + nombreSeccion(seccionId));
    }

    public void retirar(long estudianteId, long seccionId) {
        matricula.retirarPorCoordinacion(estudianteId, seccionId);
        bitacora.registrar(Objeto.MATRICULA, "Retiro por la coordinación", nombreAlumno(estudianteId) + " de " + nombreSeccion(seccionId));
    }

    /** @return cuántos estudiantes de la lista de espera recibieron una de las vacantes nuevas */
    @Transactional(timeout = 10)
    public int cambiarCupo(long seccionId, Integer cupo) {
        if (cupo == null) throw new DatosInvalidosException("Indica el nuevo cupo.");
        int anterior = secciones.bloquear(seccionId)
                .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId)).cupoMaximo();
        var asignados = comandos.cambiarCupo(seccionId, cupo);
        bitacora.registrar(Objeto.SECCION, "Cupo cambiado", nombreSeccion(seccionId) + " · " + anterior + " → " + cupo
                + (asignados.isEmpty() ? "" : " · " + asignados.size() + " desde la lista de espera"));
        log.info("evento=cupo_cambiado seccionId={} cupo={} asignadosDesdeEspera={}", seccionId, cupo, asignados);
        return asignados.size();
    }

    @Transactional
    public void crearCurso(NuevoCurso datos) {
        var codigo = codigo(datos.codigo(), "del curso");
        var nombre = nombre(datos.nombre(), "del curso");
        int creditos = rango(datos.creditos(), 1, 10, "Los créditos");
        if (cursos.existeCodigo(codigo)) throw new DatosInvalidosException("Ya existe un curso con el código " + codigo + ".");
        if (datos.prerrequisito() != null && cursos.buscar(datos.prerrequisito()).isEmpty())
            throw new DatosInvalidosException("El prerrequisito elegido no existe.");
        long id = cursos.crear(codigo, nombre, creditos, datos.prerrequisito());
        bitacora.registrar(Objeto.CURSO, "Curso creado", codigo + " · " + nombre + " · " + creditos + " créditos");
        log.info("evento=curso_creado cursoId={} codigo={}", id, codigo);
    }

    @Transactional
    public void crearSeccion(NuevaSeccion datos) {
        if (datos.cursoId() == null || cursos.buscar(datos.cursoId()).isEmpty())
            throw new DatosInvalidosException("Elige el curso de la sección.");
        var nombre = texto(datos.nombre(), 1, 30, "El nombre de la sección").toUpperCase();
        int cupo = rango(datos.cupo(), 1, MatriculaCommandService.CUPO_MAXIMO_PERMITIDO, "El cupo");
        if (secciones.existeNombre(datos.cursoId(), nombre))
            throw new DatosInvalidosException("El curso ya tiene una sección " + nombre + ".");
        var teoria = bloque(datos.teoriaDia(), datos.teoriaInicio(), datos.teoriaFin(), "La teoría");
        BloqueValidado practica = datos.practicaDia() == null ? null
                : bloque(datos.practicaDia(), datos.practicaInicio(), datos.practicaFin(), "La práctica");
        long id = secciones.crear(datos.cursoId(), nombre, cupo, docente(datos.docente()));
        secciones.crearSesion(id, TipoSesion.TEORIA, teoria.dia(), teoria.inicio(), teoria.fin());
        if (practica != null)
            secciones.crearSesion(id, TipoSesion.PRACTICA, practica.dia(), practica.inicio(), practica.fin());
        bitacora.registrar(Objeto.SECCION, "Sección creada", nombreSeccion(id) + " · cupo " + cupo);
        log.info("evento=seccion_creada seccionId={} cursoId={} cupo={}", id, datos.cursoId(), cupo);
    }

    /**
     * El alumno queda con su cuenta pendiente y recibe en su correo el enlace para crear su contraseña.
     * Si el correo no sale, el alumno igual queda registrado ({@link pe.uni.seccioncritica.exception.CorreoNoEnviadoException}).
     */
    @Transactional
    public void crearAlumno(NuevoAlumno datos) {
        var codigo = CodigoAlumno.normalizar(datos.codigo())
                .orElseThrow(() -> new DatosInvalidosException(CodigoAlumno.MENSAJE));
        var nombre = nombre(datos.nombre(), "del alumno");
        int maxCreditos = rango(datos.maxCreditos(), 1, 30, "El máximo de créditos");
        var carrera = texto(datos.carrera(), 3, 80, "La carrera");
        int ciclo = rango(datos.ciclo(), 1, 12, "El ciclo");
        var correo = correo(datos.correo());
        if (estudiantes.existeCodigo(codigo))
            throw new DatosInvalidosException("Ya existe un alumno con el código " + codigo + ".");
        if (cuentas.existeCorreo(correo))
            throw new DatosInvalidosException("Ese correo ya pertenece a otra cuenta.");
        long id = estudiantes.crear(codigo, nombre, maxCreditos, carrera, ciclo);
        cuentas.crearPendiente(id, correo);
        int aprobados = cursos.aprobarCiclosAnteriores(id, ciclo);
        bitacora.registrar(Objeto.ALUMNO, "Alumno registrado", codigo + " · " + nombre
                + (aprobados > 0 ? " · " + aprobados + " cursos aprobados (ciclos 1 a " + (ciclo - 1) + ")" : ""));
        log.info("evento=alumno_creado estudianteId={} codigo={}", id, codigo);
        // El enlace de activación sale al confirmarse el registro: el alumno no tiene que pedirlo.
        cuentaService.solicitarRecuperacion(codigo);
    }

    private String correo(String valor) { return correo(valor, dominioCorreo); }

    static String correo(String valor, String dominio) {
        var correo = valor == null ? "" : valor.strip().toLowerCase();
        if (correo.length() > 120 || !CORREO.matcher(correo).matches())
            throw new DatosInvalidosException("Ingresa un correo válido.");
        var permitidos = java.util.Arrays.stream(dominio.split(","))
                .map(d -> d.strip().toLowerCase().replaceFirst("^@", "")).filter(d -> !d.isEmpty()).toList();
        if (!permitidos.isEmpty() && permitidos.stream().noneMatch(d -> correo.endsWith("@" + d)))
            throw new DatosInvalidosException("El correo debe ser "
                    + String.join(" o ", permitidos.stream().map(d -> "@" + d).toList()) + ".");
        return correo;
    }

    private static String codigo(String valor, String de) {
        var codigo = valor == null ? "" : valor.strip();
        if (!CODIGO.matcher(codigo).matches())
            throw new DatosInvalidosException("El código " + de + " debe tener de 3 a 20 letras o números, sin espacios.");
        return codigo;
    }

    private static String nombre(String valor, String de) { return texto(valor, 2, 120, "El nombre " + de); }

    private static String texto(String valor, int minimo, int maximo, String campo) {
        var texto = valor == null ? "" : valor.strip();
        if (texto.length() < minimo || texto.length() > maximo)
            throw new DatosInvalidosException(campo + " debe tener entre " + minimo + " y " + maximo + " caracteres.");
        return texto;
    }

    private static int rango(Integer valor, int minimo, int maximo, String campo) {
        if (valor == null || valor < minimo || valor > maximo)
            throw new DatosInvalidosException(campo + " debe estar entre " + minimo + " y " + maximo + ".");
        return valor;
    }

    /** Día de la semana y horas en minutos desde las 00:00. */
    private record BloqueValidado(int dia, int inicio, int fin) {}

    private static BloqueValidado bloque(Integer dia, String inicio, String fin, String sesion) {
        int desde = minutos(inicio, sesion);
        int hasta = minutos(fin, sesion);
        validarFranja(desde, hasta, sesion);
        return new BloqueValidado(dia(dia, sesion), desde, hasta);
    }

    private static int dia(Integer dia, String sesion) {
        if (dia == null || dia < 1 || dia > 7) throw new DatosInvalidosException(sesion + " necesita un día.");
        return dia;
    }

    /** La franja debe caber en la agenda (07:00–22:00) y terminar después de empezar. */
    private static void validarFranja(int desde, int hasta, String sesion) {
        if (desde < PRIMERA_HORA || hasta > ULTIMA_HORA)
            throw new DatosInvalidosException(sesion + " debe estar entre las 7:00 a. m. y las 10:00 p. m.");
        if (hasta <= desde) throw new DatosInvalidosException(sesion + " debe terminar después de empezar.");
    }

    private static int minutos(String hora, String sesion) {
        var m = HORA.matcher(hora == null ? "" : hora.strip());
        if (!m.matches()) throw new DatosInvalidosException(sesion + " necesita hora de inicio y de fin.");
        return Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
    }
}
