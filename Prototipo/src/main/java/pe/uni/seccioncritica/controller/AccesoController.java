package pe.uni.seccioncritica.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.uni.seccioncritica.exception.CorreoNoEnviadoException;
import pe.uni.seccioncritica.exception.ClaveInvalidaException;
import pe.uni.seccioncritica.exception.EnlaceInvalidoException;
import pe.uni.seccioncritica.service.CuentaService;

/**
 * Inicio de sesión, activación de cuenta (primer acceso) y recuperación de contraseña.
 * Activar y recuperar usan el mismo enlace de un solo uso; solo cambia el texto de la pantalla.
 * El POST de /login y /logout lo atiende Spring Security.
 */
@Controller
public class AccesoController {
    private final CuentaService cuentas;
    private final boolean demo;

    public AccesoController(CuentaService cuentas,
                            @Value("${seccioncritica.demo}") boolean demo) {
        this.cuentas = cuentas;
        this.demo = demo;
    }

    @GetMapping("/login")
    public String login(@AuthenticationPrincipal UserDetails usuario) {
        // Con sesión iniciada no tiene sentido volver a ingresar: "/" lleva a la portada de cada rol.
        return usuario != null ? "redirect:/" : "login";
    }

    @GetMapping("/recuperar")
    public String recuperar(Model model) { return pantallaEnlace("recuperar", model); }

    @GetMapping("/activar")
    public String activar(Model model) { return pantallaEnlace("activar", model); }

    @PostMapping("/recuperar")
    public String solicitarRecuperacion(@RequestParam(defaultValue = "") String codigo, RedirectAttributes flash) {
        return solicitarEnlace("recuperar", codigo, flash);
    }

    @PostMapping("/activar")
    public String solicitarActivacion(@RequestParam(defaultValue = "") String codigo, RedirectAttributes flash) {
        return solicitarEnlace("activar", codigo, flash);
    }

    private static String pantallaEnlace(String modo, Model model) {
        model.addAttribute("modo", modo);
        return "recuperar";
    }

    private String solicitarEnlace(String modo, String codigo, RedirectAttributes flash) {
        if (codigo.isBlank()) {
            flash.addFlashAttribute("error", "Ingresa tu código de estudiante.");
            return "redirect:/" + modo;
        }
        var valido = pe.uni.seccioncritica.service.CodigoAlumno.normalizar(codigo);
        if (valido.isEmpty()) {
            // Solo revisa la forma del código: no dice nada sobre si existe.
            flash.addFlashAttribute("error", pe.uni.seccioncritica.service.CodigoAlumno.MENSAJE);
            return "redirect:/" + modo;
        }
        // Misma respuesta exista o no la cuenta: la página no confirma qué códigos están registrados.
        // Si el correo no sale se responde igual (no confirma que el código existe); el fallo queda en el registro.
        java.util.Optional<String> enlace;
        try {
            enlace = cuentas.solicitarRecuperacion(valido.get());
        } catch (CorreoNoEnviadoException e) {
            enlace = java.util.Optional.empty();
        }
        flash.addFlashAttribute("enviado", true);
        if (demo) enlace.ifPresent(e -> flash.addFlashAttribute("enlaceDemo", e));
        return "redirect:/" + modo;
    }

    @GetMapping("/restablecer")
    public String restablecer(@RequestParam(required = false) String token, Model model) {
        model.addAttribute("token", token);
        model.addAttribute("vigente", cuentas.enlaceVigente(token));
        return "restablecer";
    }

    @PostMapping("/restablecer")
    public String cambiar(@RequestParam(required = false) String token,
                          @RequestParam(defaultValue = "") String clave,
                          @RequestParam(defaultValue = "") String confirmacion, Model model) {
        try {
            cuentas.restablecer(token, clave, confirmacion);
            return "redirect:/login?restablecida";
        } catch (ClaveInvalidaException e) {
            model.addAttribute("token", token);
            model.addAttribute("vigente", cuentas.enlaceVigente(token));
            model.addAttribute("error", e.getMessage());
        } catch (EnlaceInvalidoException e) {
            model.addAttribute("vigente", false);
        }
        return "restablecer";
    }
}
