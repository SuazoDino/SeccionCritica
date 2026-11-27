package pe.uni.seccioncritica.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.model.NuevaSeccion;
import pe.uni.seccioncritica.model.NuevoAlumno;
import pe.uni.seccioncritica.model.NuevoCurso;
import pe.uni.seccioncritica.service.AdminService;

/** Panel de administración. Solo accesible con ROLE_ADMIN (ver SeguridadConfig). */
@Controller
@RequestMapping("/admin")
public class AdminController {
    private final AdminService admin;

    public AdminController(AdminService admin) { this.admin = admin; }

    @GetMapping
    public String ocupacion(Model model) {
        var ocupacion = admin.ocupacion();
        model.addAttribute("vista", "ocupacion");
        model.addAttribute("ocupacion", ocupacion);
        model.addAttribute("resumen", admin.resumen(ocupacion));
        return "admin";
    }

    @GetMapping("/secciones/{id}")
    public String seccion(@PathVariable long id, Model model) {
        model.addAttribute("vista", "seccion");
        model.addAttribute("seccion", admin.seccion(id));
        model.addAttribute("sesiones", admin.sesiones(id));
        model.addAttribute("matriculados", admin.matriculados(id));
        model.addAttribute("espera", admin.enEspera(id));
        return "admin";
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
        model.addAttribute("cursos", admin.cursos());
        return "admin";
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
        return "admin";
    }

    @PostMapping("/alumnos")
    public String crearAlumno(@ModelAttribute NuevoAlumno alumno, RedirectAttributes flash) {
        return guardar(() -> admin.crearAlumno(alumno),
                "Alumno registrado. Debe activar su cuenta desde \"Activa tu cuenta\" con su código.", "/admin/alumnos", flash);
    }

    private static String guardar(Runnable accion, String exito, String destino, RedirectAttributes flash) {
        try {
            accion.run();
            flash.addFlashAttribute("exito", exito);
        } catch (DatosInvalidosException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:" + destino;
    }
}
