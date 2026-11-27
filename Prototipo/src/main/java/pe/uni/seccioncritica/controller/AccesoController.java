package pe.uni.seccioncritica.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.uni.seccioncritica.exception.ClaveInvalidaException;
import pe.uni.seccioncritica.exception.EnlaceInvalidoException;
import pe.uni.seccioncritica.seguridad.UsuarioSesion;
import pe.uni.seccioncritica.service.CuentaService;
import pe.uni.seccioncritica.service.MatriculaService;

/**
 * Inicio de sesión, activación de cuenta (primer acceso) y recuperación de contraseña.
 * Activar y recuperar usan el mismo enlace de un solo uso; solo cambia el texto de la pantalla.
 * El POST de /login y /logout lo atiende Spring Security.
 */
@Controller
public class AccesoController {
    private final CuentaService cuentas;
    private final MatriculaService matricula;
    private final boolean demo;

    public AccesoController(CuentaService cuentas, MatriculaService matricula,
                            @Value("${seccioncritica.demo}") boolean demo) {
        this.cuentas = cuentas;
        this.matricula = matricula;
        this.demo = demo;
    }

    @GetMapping("/login")
    public String login(@AuthenticationPrincipal UsuarioSesion usuario, Model model) {
        if (usuario != null) return "redirect:/oferta";
        if (demo) model.addAttribute("cuentasDemo", matricula.estudiantes());
        return "login";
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
        // Misma respuesta exista o no la cuenta: la página no confirma qué códigos están registrados.
        var enlace = cuentas.solicitarRecuperacion(codigo);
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
