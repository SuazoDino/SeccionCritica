package pe.uni.seccioncritica.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.seguridad.SeguridadConfig;
import pe.uni.seccioncritica.seguridad.UsuarioSesion;
import java.time.ZonedDateTime;
import pe.uni.seccioncritica.model.Movimiento;
import pe.uni.seccioncritica.service.ConstanciaService;
import pe.uni.seccioncritica.service.HorarioIcs;
import pe.uni.seccioncritica.service.InicioService;
import pe.uni.seccioncritica.service.MatriculaService;

@Controller
public class MatriculaController {
    private static final Logger log = LoggerFactory.getLogger(MatriculaController.class);

    private final MatriculaService service;
    private final ConstanciaService constancias;
    private final InicioService inicios;
    private final HorarioIcs horarioIcs;

    public MatriculaController(MatriculaService service, ConstanciaService constancias, InicioService inicios,
                               HorarioIcs horarioIcs) {
        this.service = service;
        this.constancias = constancias;
        this.inicios = inicios;
        this.horarioIcs = horarioIcs;
    }

    @GetMapping("/")
    public String inicio(Authentication autenticacion) {
        return SeguridadConfig.esAdministrador(autenticacion) ? "redirect:/admin" : "redirect:/inicio";
    }

    @GetMapping("/inicio")
    public String inicioEstudiante(@AuthenticationPrincipal UsuarioSesion usuario, Model model) {
        long estudiante = usuario.estudianteId();
        cargarPanel(estudiante, model, "inicio");
        model.addAttribute("inicio", inicios.inicio(estudiante, ZonedDateTime.now(Movimiento.ZONA)));
        return "inicio";
    }

    @GetMapping("/oferta")
    public String oferta(@AuthenticationPrincipal UsuarioSesion usuario, Model model) {
        long estudiante = usuario.estudianteId();
        cargarPanel(estudiante, model, "oferta");
        model.addAttribute("cursos", service.oferta(estudiante));
        model.addAttribute("noHabilitados", service.noHabilitados(estudiante));
        return "panel";
    }

    @GetMapping("/avance")
    public String avance(@AuthenticationPrincipal UsuarioSesion usuario, Model model) {
        long estudiante = usuario.estudianteId();
        cargarPanel(estudiante, model, "avance");
        model.addAttribute("avance", service.avance(estudiante));
        return "panel";
    }

    /** Horario en iCalendar para el calendario del celular, Google Calendar u Outlook. */
    @GetMapping("/horario.ics")
    public Object horarioIcs(@AuthenticationPrincipal UsuarioSesion usuario, RedirectAttributes flash) {
        try {
            var ics = horarioIcs.generar(usuario.estudianteId(), ZonedDateTime.now(Movimiento.ZONA));
            return ResponseEntity.ok()
                    .contentType(new MediaType("text", "calendar", java.nio.charset.StandardCharsets.UTF_8))
                    .header(HttpHeaders.CONTENT_DISPOSITION,
                            ContentDisposition.attachment().filename("horario-" + usuario.getUsername() + ".ics").build().toString())
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .body(ics);
        } catch (DatosInvalidosException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/matriculas";
        }
    }

    @PostMapping("/cambiar")
    public String cambiarSeccion(@AuthenticationPrincipal UsuarioSesion usuario, @RequestParam long desde,
                                 @RequestParam long hacia, RedirectAttributes flash) {
        long estudiante = usuario.estudianteId();
        ejecutar(() -> service.cambiarSeccion(estudiante, desde, hacia), "cambiar de sección", estudiante, hacia,
                "Cambio de sección confirmado. Tu nueva vacante está reservada.", flash);
        return "redirect:/oferta";
    }

    @GetMapping("/matriculas")
    public String matriculas(@AuthenticationPrincipal UsuarioSesion usuario, Model model) {
        long estudiante = usuario.estudianteId();
        cargarPanel(estudiante, model, "matriculas");
        model.addAttribute("agenda", service.agenda(estudiante));
        model.addAttribute("inscripciones", service.inscripciones(estudiante));
        return "panel";
    }

    @GetMapping("/historial")
    public String historial(@AuthenticationPrincipal UsuarioSesion usuario, Model model) {
        long estudiante = usuario.estudianteId();
        cargarPanel(estudiante, model, "historial");
        model.addAttribute("movimientos", service.historial(estudiante));
        return "panel";
    }

    @GetMapping("/constancia")
    public Object constancia(@AuthenticationPrincipal UsuarioSesion usuario, RedirectAttributes flash) {
        try {
            var pdf = constancias.generar(usuario.estudianteId());
            var nombre = "constancia-matricula-" + usuario.getUsername() + ".pdf";
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_PDF)
                    .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(nombre).build().toString())
                    .header(HttpHeaders.CACHE_CONTROL, "no-store")
                    .body(pdf);
        } catch (DatosInvalidosException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/matriculas";
        }
    }

    @PostMapping("/espera")
    public String unirseEspera(@AuthenticationPrincipal UsuarioSesion usuario, @RequestParam long seccion,
                               RedirectAttributes flash) {
        long estudiante = usuario.estudianteId();
        ejecutar(() -> service.unirseEspera(estudiante, seccion), "unirse a la espera", estudiante, seccion,
                "Te anotamos en la lista de espera. Si se libera una vacante y cumples las reglas, se te matricula automáticamente.",
                flash);
        return "redirect:/oferta";
    }

    @PostMapping("/espera/salir")
    public String salirEspera(@AuthenticationPrincipal UsuarioSesion usuario, @RequestParam long seccion,
                              RedirectAttributes flash) {
        long estudiante = usuario.estudianteId();
        ejecutar(() -> service.salirEspera(estudiante, seccion), "salir de la espera", estudiante, seccion,
                "Saliste de la lista de espera.", flash);
        return "redirect:/oferta";
    }

    @PostMapping("/matricular")
    public String matricular(@AuthenticationPrincipal UsuarioSesion usuario, @RequestParam long seccion,
                             RedirectAttributes flash) {
        long estudiante = usuario.estudianteId();
        ejecutar(() -> service.matricular(estudiante, seccion), "matricular", estudiante, seccion,
                "Matrícula confirmada. Tu vacante está reservada.", flash);
        return "redirect:/oferta";
    }

    @PostMapping("/retirar")
    public String retirar(@AuthenticationPrincipal UsuarioSesion usuario, @RequestParam long seccion,
                          RedirectAttributes flash) {
        long estudiante = usuario.estudianteId();
        ejecutar(() -> service.retirar(estudiante, seccion), "retirar", estudiante, seccion,
                "Retiro realizado. La vacante vuelve a estar disponible.", flash);
        return "redirect:/matriculas";
    }

    private void cargarPanel(long estudiante, Model model, String vista) {
        model.addAttribute("estudiante", service.estudiante(estudiante));
        model.addAttribute("creditos", service.creditos(estudiante));
        model.addAttribute("vista", vista);
    }

    /**
     * Los rechazos por regla y la contención momentánea de la base vuelven al panel con un mensaje,
     * en vez de una página de error. Lo demás lo resuelve {@link ManejadorErrores}.
     */
    private void ejecutar(Runnable operacion, String accion, long estudiante, long seccion,
                          String exito, RedirectAttributes flash) {
        try {
            operacion.run();
            flash.addFlashAttribute("exito", exito);
        } catch (MatriculaRechazadaException e) {
            log.warn("Rechazo al {}: estudiante={} seccion={} regla={} motivo={}",
                    accion, estudiante, seccion, e.getClass().getSimpleName(), e.getMessage());
            flash.addFlashAttribute("error", e.getMessage());
        } catch (TransientDataAccessException e) {
            log.warn("Contención al {}: estudiante={} seccion={} causa={}", accion, estudiante, seccion, e.toString());
            flash.addFlashAttribute("error",
                    "Hay muchas solicitudes en este momento y no se modificó nada. Intenta nuevamente en unos segundos.");
        }
    }
}
