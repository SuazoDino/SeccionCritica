package pe.uni.seccioncritica.controller;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.uni.seccioncritica.exception.ClaveInvalidaException;
import pe.uni.seccioncritica.seguridad.UsuarioSesion;
import pe.uni.seccioncritica.service.CuentaService;
import pe.uni.seccioncritica.service.MatriculaService;

/** "Mi cuenta": datos del estudiante y cambio de contraseña con la sesión iniciada. */
@Controller
public class CuentaController {
    private final CuentaService cuentas;
    private final MatriculaService matricula;

    public CuentaController(CuentaService cuentas, MatriculaService matricula) {
        this.cuentas = cuentas;
        this.matricula = matricula;
    }

    /** "Mi perfil": datos personales, académicos y seguridad de la cuenta. */
    @GetMapping("/cuenta")
    public String cuenta(@AuthenticationPrincipal UsuarioSesion usuario, Model model) {
        long id = usuario.estudianteId();
        model.addAttribute("vista", "perfil");
        model.addAttribute("estudiante", matricula.estudiante(id));
        model.addAttribute("creditos", matricula.creditos(id));
        model.addAttribute("inscripciones", matricula.inscripciones(id));
        model.addAttribute("cuenta", cuentas.cuenta(id));
        return "cuenta";
    }

    @PostMapping("/cuenta/clave")
    public String cambiarClave(@AuthenticationPrincipal UsuarioSesion usuario,
                               @RequestParam(defaultValue = "") String actual,
                               @RequestParam(defaultValue = "") String clave,
                               @RequestParam(defaultValue = "") String confirmacion,
                               RedirectAttributes flash) {
        try {
            cuentas.cambiarClave(usuario.estudianteId(), actual, clave, confirmacion);
            flash.addFlashAttribute("exito", "Tu contraseña se actualizó. Te enviamos un aviso a tu correo.");
        } catch (ClaveInvalidaException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/cuenta";
    }
}
