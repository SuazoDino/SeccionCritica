package pe.uni.seccioncritica.controller;

import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import pe.uni.seccioncritica.service.CalendarioAcademico;

/** Datos que todas las páginas muestran en su cabecera. */
@ControllerAdvice
public class DatosComunes {
    private final CalendarioAcademico calendario;

    public DatosComunes(CalendarioAcademico calendario) { this.calendario = calendario; }

    @ModelAttribute("periodo")
    public String periodo() { return calendario.periodo(); }
}
