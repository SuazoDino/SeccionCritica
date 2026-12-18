package pe.uni.seccioncritica.controller;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.uni.seccioncritica.exception.CorreoNoEnviadoException;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.exception.ServicioExternoNoDisponibleException;
import pe.uni.seccioncritica.model.ConfiguracionCalendario;
import pe.uni.seccioncritica.model.CursoAdmin;
import pe.uni.seccioncritica.model.EdicionAlumno;
import pe.uni.seccioncritica.model.EdicionCurso;
import pe.uni.seccioncritica.model.EdicionSeccion;
import pe.uni.seccioncritica.model.ModoMatricula;
import pe.uni.seccioncritica.model.Movimiento;
import pe.uni.seccioncritica.model.NuevaSeccion;
import pe.uni.seccioncritica.model.NuevoAlumno;
import pe.uni.seccioncritica.model.NuevoCurso;
import pe.uni.seccioncritica.model.OcupacionSeccion;
import pe.uni.seccioncritica.seguridad.AdministradorSesion;
import pe.uni.seccioncritica.service.AdminService;
import pe.uni.seccioncritica.service.Bitacora;
import pe.uni.seccioncritica.service.CalendarioAcademico;
import pe.uni.seccioncritica.service.ReporteService;

/** Panel de administración. Solo accesible con ROLE_ADMIN (ver SeguridadConfig). */
@Controller
@RequestMapping("/admin")
public class AdminController {
    private final AdminService admin;
    private final CalendarioAcademico calendario;
    private final ReporteService reportes;
    private final Bitacora bitacora;
    private final int creditosSugeridos;
    private final int cicloSugerido;

    public AdminController(AdminService admin, CalendarioAcademico calendario, ReporteService reportes, Bitacora bitacora,
                           @Value("${seccioncritica.alumnos.max-creditos:20}") int creditosSugeridos,
                           @Value("${seccioncritica.alumnos.ciclo:1}") int cicloSugerido) {
        this.creditosSugeridos = creditosSugeridos;
        this.cicloSugerido = cicloSugerido;
        this.admin = admin;
        this.calendario = calendario;
        this.reportes = reportes;
        this.bitacora = bitacora;
    }

    /** Nombre que muestra la barra superior del panel. */
    @ModelAttribute("administrador")
    public String administrador(@AuthenticationPrincipal AdministradorSesion sesion) {
        if (sesion == null) return "Administrador";
        return sesion.nombre() == null || sesion.nombre().isBlank() ? sesion.getUsername() : sesion.nombre();
    }

    @GetMapping
    public String ocupacion(Model model) {
        var ocupacion = admin.ocupacion();
        model.addAttribute("vista", "ocupacion");
        model.addAttribute("ocupacion", ocupacion);
        model.addAttribute("resumen", admin.resumen(ocupacion));
        estadoMatricula(model);
        return "admin";
    }

    private void estadoMatricula(Model model) {
        var ahora = java.time.LocalDateTime.now(Movimiento.ZONA);
        model.addAttribute("matriculaAbierta", calendario.matriculaAbierta(ahora));
        model.addAttribute("estadoMatricula", calendario.estadoMatricula(ahora));
    }

    @GetMapping("/secciones/{id}")
    public String seccion(@PathVariable long id, Model model) {
        model.addAttribute("vista", "seccion");
        model.addAttribute("seccion", admin.seccion(id));
        model.addAttribute("sesiones", admin.sesiones(id));
        model.addAttribute("matriculados", admin.matriculados(id));
        model.addAttribute("espera", admin.enEspera(id));
        model.addAttribute("eliminable", admin.seccionEliminable(id));
        return "admin";
    }

    @PostMapping("/secciones/{id}/eliminar")
    public String eliminarSeccion(@PathVariable long id, RedirectAttributes flash) {
        try {
            long curso = admin.eliminarSeccion(id);
            flash.addFlashAttribute("exito", "Sección eliminada.");
            return "redirect:/admin/cursos/" + curso;
        } catch (DatosInvalidosException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/secciones/" + id;
        }
    }

    /** Matriculados y lista de espera de la sección, para abrir en Excel. */
    @GetMapping("/secciones/{id}/lista.csv")
    public ResponseEntity<byte[]> listaSeccion(@PathVariable long id) {
        var o = admin.seccion(id);
        return csv(reportes.seccion(id), "lista-" + o.codigo() + "-" + o.seccion() + ".csv");
    }

    @GetMapping("/matriculas.csv")
    public ResponseEntity<byte[]> listaCompleta() {
        return csv(reportes.todas(), "matriculas-" + calendario.periodo() + ".csv");
    }

    @GetMapping("/alumnos.csv")
    public ResponseEntity<byte[]> listaAlumnos() {
        return csv(reportes.alumnos(admin.alumnos()), "alumnos-" + calendario.periodo() + ".csv");
    }

    private static ResponseEntity<byte[]> csv(byte[] contenido, String archivo) {
        // Solo letras, números, guion y punto: el nombre sale de datos que escribe el administrador.
        var nombre = archivo.replaceAll("[^A-Za-z0-9.-]", "_");
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nombre).build().toString())
                .body(contenido);
    }

    @PostMapping("/secciones/{id}")
    public String editarSeccion(@PathVariable long id, @ModelAttribute EdicionSeccion datos, RedirectAttributes flash) {
        return guardar(() -> admin.editarSeccion(id, datos), "Sección actualizada.", "/admin/secciones/" + id, flash);
    }

    @PostMapping("/secciones/{id}/estado")
    public String estadoSeccion(@PathVariable long id, @RequestParam boolean activa, RedirectAttributes flash) {
        return guardar(() -> admin.cambiarEstadoSeccion(id, activa),
                activa ? "Sección activada: vuelve a la oferta." : "Sección desactivada: ya no aparece en la oferta.",
                "/admin/secciones/" + id, flash);
    }

    @PostMapping("/secciones/{id}/cupo")
    public String cambiarCupo(@PathVariable long id, @RequestParam(required = false) Integer cupo,
                              RedirectAttributes flash) {
        try {
            int asignados = admin.cambiarCupo(id, cupo);
            flash.addFlashAttribute("exito", asignados == 0 ? "Cupo actualizado."
                    : "Cupo actualizado. " + asignados + (asignados == 1 ? " estudiante recibió" : " estudiantes recibieron")
                      + " su vacante desde la lista de espera.");
        } catch (DatosInvalidosException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/secciones/" + id;
    }

    @GetMapping("/oferta")
    public String oferta(Model model) {
        model.addAttribute("vista", "oferta");
        cursosYSecciones(model);
        return "admin";
    }

    /** Cursos, el código de cada uno por id (para mostrar el prerrequisito) y secciones agrupadas por código. */
    private void cursosYSecciones(Model model) {
        List<CursoAdmin> cursos = admin.cursosAdmin();
        model.addAttribute("cursos", cursos);
        model.addAttribute("codigos", cursos.stream()
                .collect(Collectors.toMap(CursoAdmin::id, CursoAdmin::codigo, (a, b) -> a, TreeMap::new)));
        Map<String, List<OcupacionSeccion>> secciones = admin.ocupacion().stream()
                .collect(Collectors.groupingBy(OcupacionSeccion::codigo, LinkedHashMap::new, Collectors.toList()));
        model.addAttribute("secciones", secciones);
    }

    @GetMapping("/cursos/{id}")
    public String curso(@PathVariable long id, Model model) {
        model.addAttribute("vista", "curso");
        model.addAttribute("curso", admin.curso(id));
        model.addAttribute("eliminable", admin.cursoEliminable(id));
        cursosYSecciones(model);
        return "admin";
    }

    @PostMapping("/cursos/{id}")
    public String editarCurso(@PathVariable long id, @ModelAttribute EdicionCurso datos, RedirectAttributes flash) {
        return guardar(() -> admin.editarCurso(id, datos), "Curso actualizado.", "/admin/cursos/" + id, flash);
    }

    @PostMapping("/cursos/{id}/eliminar")
    public String eliminarCurso(@PathVariable long id, RedirectAttributes flash) {
        try {
            admin.eliminarCurso(id);
            flash.addFlashAttribute("exito", "Curso eliminado.");
            return "redirect:/admin/oferta";
        } catch (DatosInvalidosException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/cursos/" + id;
        }
    }

    @PostMapping("/cursos/{id}/estado")
    public String estadoCurso(@PathVariable long id, @RequestParam boolean activo, RedirectAttributes flash) {
        return guardar(() -> admin.cambiarEstadoCurso(id, activo),
                activo ? "Curso activado: sus secciones activas vuelven a la oferta."
                        : "Curso desactivado: ni él ni sus secciones aparecen en la oferta.",
                "/admin/cursos/" + id, flash);
    }

    @PostMapping("/cursos")
    public String crearCurso(@ModelAttribute NuevoCurso curso, RedirectAttributes flash) {
        return guardar(() -> admin.crearCurso(curso), "Curso creado. Ahora agrégale una sección.", "/admin/oferta", flash);
    }

    @PostMapping("/secciones")
    public String crearSeccion(@ModelAttribute NuevaSeccion seccion, RedirectAttributes flash) {
        return guardar(() -> admin.crearSeccion(seccion), "Sección creada y publicada en la oferta.", "/admin/oferta", flash);
    }

    @GetMapping("/alumnos")
    public String alumnos(Model model) {
        model.addAttribute("vista", "alumnos");
        model.addAttribute("alumnos", admin.alumnos());
        model.addAttribute("creditosSugeridos", creditosSugeridos);
        model.addAttribute("cicloSugerido", cicloSugerido);
        return "admin";
    }

    @PostMapping("/alumnos")
    public String crearAlumno(@ModelAttribute NuevoAlumno alumno, RedirectAttributes flash) {
        try {
            return guardar(() -> admin.crearAlumno(alumno),
                    "Alumno registrado. Le enviamos a su correo el enlace para crear su contraseña.", "/admin/alumnos", flash);
        } catch (CorreoNoEnviadoException e) {
            flash.addFlashAttribute("error", "Alumno registrado, pero el correo no salió. Reenvía el enlace desde su ficha.");
            return "redirect:/admin/alumnos";
        }
    }

    @GetMapping("/alumnos/{id}")
    public String ficha(@PathVariable long id, Model model) {
        model.addAttribute("vista", "ficha");
        model.addAttribute("ficha", admin.ficha(id));
        model.addAttribute("opciones", admin.opcionesDeMatricula(id));
        model.addAttribute("eliminable", admin.alumnoEliminable(id));
        return "admin";
    }

    @PostMapping("/alumnos/{id}")
    public String editarAlumno(@PathVariable long id, @ModelAttribute EdicionAlumno datos, RedirectAttributes flash) {
        return guardar(() -> admin.editarAlumno(id, datos), "Datos del alumno actualizados.", ficha(id), flash);
    }

    @PostMapping("/alumnos/{id}/estado")
    public String estadoAlumno(@PathVariable long id, @RequestParam boolean activo, RedirectAttributes flash) {
        return guardar(() -> admin.cambiarEstadoAlumno(id, activo),
                activo ? "Alumno activado: ya puede iniciar sesión." : "Alumno desactivado: ya no puede iniciar sesión.",
                ficha(id), flash);
    }

    @PostMapping("/alumnos/{id}/eliminar")
    public String eliminarAlumno(@PathVariable long id, RedirectAttributes flash) {
        try {
            admin.eliminarAlumno(id);
            flash.addFlashAttribute("exito", "Alumno eliminado.");
            return "redirect:/admin/alumnos";
        } catch (DatosInvalidosException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:" + ficha(id);
        }
    }

    @PostMapping("/alumnos/{id}/desbloquear")
    public String desbloquear(@PathVariable long id, RedirectAttributes flash) {
        return guardar(() -> admin.desbloquear(id), "Cuenta desbloqueada: ya puede intentar ingresar.", ficha(id), flash);
    }

    @PostMapping("/alumnos/{id}/enlace")
    public String reenviarEnlace(@PathVariable long id, RedirectAttributes flash) {
        try {
            flash.addFlashAttribute("exito", "Enlace enviado a " + admin.reenviarEnlace(id) + ".");
        } catch (DatosInvalidosException | CorreoNoEnviadoException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + ficha(id);
    }

    @PostMapping("/alumnos/{id}/matricular")
    public String matricular(@PathVariable long id, @RequestParam(required = false) Long seccion, RedirectAttributes flash) {
        return guardar(() -> admin.matricular(id, seccion), "Alumno matriculado.", ficha(id), flash);
    }

    @PostMapping("/alumnos/{id}/retirar")
    public String retirar(@PathVariable long id, @RequestParam long seccion, RedirectAttributes flash) {
        return guardar(() -> admin.retirar(id, seccion), "Alumno retirado del curso. Su vacante quedó libre.", ficha(id), flash);
    }

    private static String ficha(long id) { return "/admin/alumnos/" + id; }

    @GetMapping("/bitacora")
    public String bitacora(Model model) {
        model.addAttribute("vista", "bitacora");
        model.addAttribute("registros", bitacora.recientes());
        return "admin";
    }

    @GetMapping("/calendario")
    public String calendario(Model model) {
        model.addAttribute("vista", "calendario");
        model.addAttribute("calendario", calendario.configuracion());
        model.addAttribute("modos", ModoMatricula.values());
        estadoMatricula(model);
        return "admin";
    }

    @PostMapping("/calendario")
    public String guardarCalendario(@RequestParam(required = false) ModoMatricula modo,
                                    @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate matriculaInicio,
                                    @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate matriculaFin,
                                    @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate retiroLimite,
                                    @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate clasesInicio,
                                    @RequestParam(required = false) @DateTimeFormat(iso = ISO.TIME) java.time.LocalTime horaApertura,
                                    @RequestParam(required = false) @DateTimeFormat(iso = ISO.TIME) java.time.LocalTime horaCierre,
                                    RedirectAttributes flash) {
        return guardar(() -> calendario.guardar(new ConfiguracionCalendario(modo, matriculaInicio, matriculaFin,
                retiroLimite, clasesInicio, horaApertura, horaCierre)), "Calendario de matrícula guardado.",
                "/admin/calendario", flash);
    }

    /**
     * Ejecuta la acción y vuelve a {@code destino} con un mensaje. Los rechazos de negocio (datos inválidos,
     * reglas de matrícula, verificación académica caída) se muestran como error en la misma página.
     */
    private static String guardar(Runnable accion, String exito, String destino, RedirectAttributes flash) {
        try {
            accion.run();
            flash.addFlashAttribute("exito", exito);
        } catch (DatosInvalidosException | MatriculaRechazadaException | ServicioExternoNoDisponibleException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + destino;
    }
}
