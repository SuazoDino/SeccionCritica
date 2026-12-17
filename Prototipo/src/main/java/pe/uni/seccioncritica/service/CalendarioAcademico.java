package pe.uni.seccioncritica.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.uni.seccioncritica.exception.DatosInvalidosException;
import pe.uni.seccioncritica.model.ConfiguracionCalendario;
import pe.uni.seccioncritica.model.FechaClave;
import pe.uni.seccioncritica.model.ModoMatricula;
import pe.uni.seccioncritica.model.RegistroBitacora.Objeto;
import pe.uni.seccioncritica.repository.CalendarioRepository;
import pe.uni.seccioncritica.service.reglas.PlazoMatricula;

/**
 * Período de matrícula: si está abierta y sus fechas. La coordinación lo cambia desde el panel y se guarda en la
 * base; mientras no lo haga rigen las fechas de {@code seccioncritica.calendario.*}. Sin configuración guardada,
 * {@code aplicar-plazo=false} (la demo) deja la matrícula abierta en cualquier fecha.
 */
@Component
public class CalendarioAcademico implements PlazoMatricula {
    private static final Logger log = LoggerFactory.getLogger(CalendarioAcademico.class);

    private final CalendarioRepository repositorio;
    private final Bitacora bitacora;
    private final String periodo;
    private final ConfiguracionCalendario porDefecto;

    public CalendarioAcademico(CalendarioRepository repositorio, Bitacora bitacora,
                               @Value("${seccioncritica.periodo}") String periodo,
                               @Value("${seccioncritica.calendario.aplicar-plazo:false}") boolean aplicarPlazo,
                               @Value("${seccioncritica.calendario.matricula-inicio}") LocalDate matriculaInicio,
                               @Value("${seccioncritica.calendario.matricula-fin}") LocalDate matriculaFin,
                               @Value("${seccioncritica.calendario.retiro-limite}") LocalDate retiroLimite,
                               @Value("${seccioncritica.calendario.clases-inicio}") LocalDate clasesInicio) {
        this.repositorio = repositorio;
        this.bitacora = bitacora;
        this.periodo = periodo;
        this.porDefecto = new ConfiguracionCalendario(aplicarPlazo ? ModoMatricula.SEGUN_CALENDARIO : ModoMatricula.ABIERTA,
                matriculaInicio, matriculaFin, retiroLimite, clasesInicio);
    }

    public String periodo() { return periodo; }

    public ConfiguracionCalendario configuracion() { return repositorio.buscar().orElse(porDefecto); }

    @Transactional
    public void guardar(ConfiguracionCalendario nueva) {
        if (nueva.modo() == null) throw new DatosInvalidosException("Elige si la matrícula está abierta o cerrada.");
        if (nueva.matriculaInicio() == null || nueva.matriculaFin() == null || nueva.retiroLimite() == null
                || nueva.clasesInicio() == null)
            throw new DatosInvalidosException("Completa todas las fechas del calendario.");
        if (nueva.matriculaFin().isBefore(nueva.matriculaInicio()))
            throw new DatosInvalidosException("El cierre de matrícula no puede ser antes de su inicio.");
        if (nueva.retiroLimite().isBefore(nueva.matriculaInicio()))
            throw new DatosInvalidosException("El último día de retiro no puede ser antes del inicio de matrícula.");
        repositorio.guardar(nueva);
        bitacora.registrar(Objeto.CALENDARIO, "Calendario guardado", "Matrícula " + nueva.modo().etiqueta().toLowerCase()
                + " · del " + nueva.matriculaInicio() + " al " + nueva.matriculaFin());
        log.info("evento=calendario_cambiado modo={} inicio={} fin={}", nueva.modo(), nueva.matriculaInicio(),
                nueva.matriculaFin());
    }

    @Override
    public Optional<String> motivoCierre(LocalDate hoy) {
        var c = configuracion();
        return switch (c.modo()) {
            case ABIERTA -> Optional.empty();
            case CERRADA -> Optional.of("La matrícula está cerrada por la coordinación académica.");
            case SEGUN_CALENDARIO -> {
                if (hoy.isBefore(c.matriculaInicio()))
                    yield Optional.of("La matrícula aún no empieza: abre el " + c.matriculaInicio() + ".");
                if (hoy.isAfter(c.matriculaFin())) yield Optional.of("La matrícula cerró el " + c.matriculaFin() + ".");
                yield Optional.empty();
            }
        };
    }

    public boolean matriculaAbierta(LocalDate hoy) { return motivoCierre(hoy).isEmpty(); }

    public String estadoMatricula(LocalDate hoy) {
        var c = configuracion();
        if (matriculaAbierta(hoy)) return "Matrícula abierta";
        if (c.modo() == ModoMatricula.SEGUN_CALENDARIO && hoy.isBefore(c.matriculaInicio())) return "Matrícula próxima";
        return "Matrícula cerrada";
    }

    /** Fecha de cierre que se puede anunciar al estudiante: vacía si la matrícula está cerrada o ya pasó la fecha. */
    public Optional<LocalDate> cierre(LocalDate hoy) {
        var fin = configuracion().matriculaFin();
        return matriculaAbierta(hoy) && !fin.isBefore(hoy) ? Optional.of(fin) : Optional.empty();
    }

    public List<FechaClave> fechas(LocalDate hoy) {
        var c = configuracion();
        return List.of(
                new FechaClave("Inicio de matrícula", c.matriculaInicio(), hoy),
                new FechaClave("Cierre de matrícula", c.matriculaFin(), hoy),
                new FechaClave("Último día de retiro", c.retiroLimite(), hoy),
                new FechaClave("Inicio de clases", c.clasesInicio(), hoy));
    }
}
