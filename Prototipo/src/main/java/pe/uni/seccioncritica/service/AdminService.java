package pe.uni.seccioncritica.service;

import java.util.List;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.AlumnoResumen;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.NuevaSeccion;
import pe.uni.seccioncritica.model.NuevoAlumno;
import pe.uni.seccioncritica.model.NuevoCurso;
import pe.uni.seccioncritica.model.OcupacionSeccion;
import pe.uni.seccioncritica.model.ResumenAdmin;
import pe.uni.seccioncritica.model.Sesion;
import pe.uni.seccioncritica.model.TipoSesion;
import pe.uni.seccioncritica.repository.CuentaRepository;
import pe.uni.seccioncritica.repository.CursoRepository;
import pe.uni.seccioncritica.repository.EsperaRepository;
import pe.uni.seccioncritica.repository.EstudianteRepository;
import pe.uni.seccioncritica.repository.MatriculaRepository;
import pe.uni.seccioncritica.repository.SeccionRepository;

/** Operaciones del panel de administración: oferta académica, cupos y alumnos. */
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
    private final MatriculaCommandService comandos;

    public AdminService(SeccionRepository secciones, CursoRepository cursos, EstudianteRepository estudiantes,
                        CuentaRepository cuentas, MatriculaRepository matriculas, EsperaRepository esperas,
                        MatriculaCommandService comandos) {
        this.secciones = secciones;
        this.cursos = cursos;
        this.estudiantes = estudiantes;
        this.cuentas = cuentas;
        this.matriculas = matriculas;
        this.esperas = esperas;
        this.comandos = comandos;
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
    public List<AlumnoResumen> alumnos() { return estudiantes.resumenes(); }

    /** @return cuántos estudiantes de la lista de espera recibieron una de las vacantes nuevas */
    public int cambiarCupo(long seccionId, Integer cupo) {
        if (cupo == null) throw new DatosInvalidosException("Indica el nuevo cupo.");
        var asignados = comandos.cambiarCupo(seccionId, cupo);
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
        long id = secciones.crear(datos.cursoId(), nombre, cupo);
        secciones.crearSesion(id, TipoSesion.TEORIA, teoria.dia(), teoria.inicio(), teoria.fin());
        if (practica != null)
            secciones.crearSesion(id, TipoSesion.PRACTICA, practica.dia(), practica.inicio(), practica.fin());
        log.info("evento=seccion_creada seccionId={} cursoId={} cupo={}", id, datos.cursoId(), cupo);
    }

    /** El alumno queda con su cuenta pendiente: crea su contraseña desde "Activa tu cuenta". */
    @Transactional
    public void crearAlumno(NuevoAlumno datos) {
        var codigo = codigo(datos.codigo(), "del alumno").toUpperCase();
        var nombre = nombre(datos.nombre(), "del alumno");
        int maxCreditos = rango(datos.maxCreditos(), 1, 30, "El máximo de créditos");
        var carrera = texto(datos.carrera(), 3, 80, "La carrera");
        int ciclo = rango(datos.ciclo(), 1, 12, "El ciclo");
        var correo = datos.correo() == null ? "" : datos.correo().strip().toLowerCase();
        if (correo.length() > 120 || !CORREO.matcher(correo).matches())
            throw new DatosInvalidosException("Ingresa un correo válido.");
        if (estudiantes.existeCodigo(codigo))
            throw new DatosInvalidosException("Ya existe un alumno con el código " + codigo + ".");
        if (cuentas.existeCorreo(correo))
            throw new DatosInvalidosException("Ese correo ya pertenece a otra cuenta.");
        long id = estudiantes.crear(codigo, nombre, maxCreditos, carrera, ciclo);
        cuentas.crearPendiente(id, correo);
        log.info("evento=alumno_creado estudianteId={} codigo={}", id, codigo);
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
            throw new DatosInvalidosException(sesion + " debe estar entre las 07:00 y las 22:00.");
        if (hasta <= desde) throw new DatosInvalidosException(sesion + " debe terminar después de empezar.");
    }

    private static int minutos(String hora, String sesion) {
        var m = HORA.matcher(hora == null ? "" : hora.strip());
        if (!m.matches()) throw new DatosInvalidosException(sesion + " necesita hora de inicio y de fin.");
        return Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2));
    }
}
