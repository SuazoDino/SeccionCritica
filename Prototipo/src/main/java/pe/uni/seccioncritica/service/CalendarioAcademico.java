package pe.uni.seccioncritica.service;

import java.time.LocalDate;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import pe.uni.seccioncritica.model.FechaClave;

/**
 * Fechas del período académico, definidas por configuración ({@code seccioncritica.calendario.*}).
 * Se muestran al estudiante; las reglas de matrícula no dependen de ellas.
 */
@Component
public class CalendarioAcademico {
    private final String periodo;
    private final LocalDate matriculaInicio;
    private final LocalDate matriculaFin;
    private final LocalDate retiroLimite;
    private final LocalDate clasesInicio;

    public CalendarioAcademico(@Value("${seccioncritica.periodo}") String periodo,
                               @Value("${seccioncritica.calendario.matricula-inicio}") LocalDate matriculaInicio,
                               @Value("${seccioncritica.calendario.matricula-fin}") LocalDate matriculaFin,
                               @Value("${seccioncritica.calendario.retiro-limite}") LocalDate retiroLimite,
                               @Value("${seccioncritica.calendario.clases-inicio}") LocalDate clasesInicio) {
        this.periodo = periodo;
        this.matriculaInicio = matriculaInicio;
        this.matriculaFin = matriculaFin;
        this.retiroLimite = retiroLimite;
        this.clasesInicio = clasesInicio;
    }

    public String periodo() { return periodo; }
    public LocalDate matriculaFin() { return matriculaFin; }

    public boolean matriculaAbierta(LocalDate hoy) { return !hoy.isBefore(matriculaInicio) && !hoy.isAfter(matriculaFin); }

    public String estadoMatricula(LocalDate hoy) {
        if (hoy.isBefore(matriculaInicio)) return "Matrícula próxima";
        if (hoy.isAfter(matriculaFin)) return "Matrícula cerrada";
        return "Matrícula abierta";
    }

    public List<FechaClave> fechas(LocalDate hoy) {
        return List.of(
                new FechaClave("Inicio de matrícula", matriculaInicio, hoy),
                new FechaClave("Cierre de matrícula", matriculaFin, hoy),
                new FechaClave("Último día de retiro", retiroLimite, hoy),
                new FechaClave("Inicio de clases", clasesInicio, hoy));
    }
}
