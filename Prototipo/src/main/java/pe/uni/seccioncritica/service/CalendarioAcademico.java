package pe.uni.seccioncritica.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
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
 * Período de matrícula: si está abierta, sus fechas y la hora exacta en que abre y cierra (hora de Lima). La coordinación lo cambia desde el panel y se guarda en la
 * base; mientras no lo haga rigen las fechas de {@code seccioncritica.calendario.*}. Sin configuración guardada,
 * {@code aplicar-plazo=false} (la demo) deja la matrícula abierta en cualquier fecha.
 */
@Component
public class CalendarioAcademico implements PlazoMatricula {
    private static final Logger log = LoggerFactory.getLogger(CalendarioAcademico.class);
    /** "sábado 19 de diciembre a las 10:00" */
    static final DateTimeFormatter MOMENTO =
            DateTimeFormatter.ofPattern("EEEE d 'de' MMMM 'a las' HH:mm", Locale.forLanguageTag("es-PE"));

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
                               @Value("${seccioncritica.calendario.clases-inicio}") LocalDate clasesInicio,
                               @Value("${seccioncritica.calendario.hora-apertura:00:00}") LocalTime horaApertura,
                               @Value("${seccioncritica.calendario.hora-cierre:23:59}") LocalTime horaCierre) {
        this.repositorio = repositorio;
        this.bitacora = bitacora;
        this.periodo = periodo;
        this.porDefecto = new ConfiguracionCalendario(aplicarPlazo ? ModoMatricula.SEGUN_CALENDARIO : ModoMatricula.ABIERTA,
                matriculaInicio, matriculaFin, retiroLimite, clasesInicio, horaApertura, horaCierre);
    }

    public String periodo() { return periodo; }

    public ConfiguracionCalendario configuracion() { return repositorio.buscar().orElse(porDefecto); }

    @Transactional
    public void guardar(ConfiguracionCalendario nueva) {
        if (nueva.modo() == null) throw new DatosInvalidosException("Elige si la matrícula está abierta o cerrada.");
        if (nueva.matriculaInicio() == null || nueva.matriculaFin() == null || nueva.retiroLimite() == null
                || nueva.clasesInicio() == null)
            throw new DatosInvalidosException("Completa todas las fechas del calendario.");
        if (!nueva.cierre().isAfter(nueva.apertura()))
            throw new DatosInvalidosException("El cierre de matrícula debe ser después de su apertura.");
        if (nueva.retiroLimite().isBefore(nueva.matriculaInicio()))
            throw new DatosInvalidosException("El último día de retiro no puede ser antes del inicio de matrícula.");
        repositorio.guardar(nueva);
        bitacora.registrar(Objeto.CALENDARIO, "Calendario guardado", "Matrícula " + nueva.modo().etiqueta().toLowerCase()
                + " · abre el " + nueva.apertura().format(MOMENTO) + " · cierra el " + nueva.matriculaFin().atTime(nueva.horaCierre()).format(MOMENTO));
        log.info("evento=calendario_cambiado modo={} apertura={} cierre={}", nueva.modo(), nueva.apertura(),
                nueva.matriculaFin().atTime(nueva.horaCierre()));
    }

    @Override
    public Optional<String> motivoCierre(LocalDateTime ahora) {
        var c = configuracion();
        return switch (c.modo()) {
            case ABIERTA -> Optional.empty();
            case CERRADA -> Optional.of("La matrícula está cerrada por la coordinación académica.");
            case SEGUN_CALENDARIO -> {
                if (ahora.isBefore(c.apertura()))
                    yield Optional.of("La matrícula aún no empieza: abre el " + c.apertura().format(MOMENTO) + ".");
                if (ahora.isAfter(c.cierre()))
                    yield Optional.of("La matrícula cerró el " + c.matriculaFin().atTime(c.horaCierre()).format(MOMENTO) + ".");
                yield Optional.empty();
            }
        };
    }

    public boolean matriculaAbierta(LocalDateTime ahora) { return motivoCierre(ahora).isEmpty(); }

    public String estadoMatricula(LocalDateTime ahora) {
        if (matriculaAbierta(ahora)) return "Matrícula abierta";
        return proximaApertura(ahora).isPresent() ? "Matrícula próxima" : "Matrícula cerrada";
    }

    /** Cuándo abrirá la matrícula, si rige el calendario y todavía no llega la hora de apertura. */
    public Optional<LocalDateTime> proximaApertura(LocalDateTime ahora) {
        var c = configuracion();
        return c.modo() == ModoMatricula.SEGUN_CALENDARIO && ahora.isBefore(c.apertura())
                ? Optional.of(c.apertura()) : Optional.empty();
    }

    /** Cierre que se puede anunciar al estudiante: vacío si la matrícula está cerrada o ya pasó el cierre. */
    public Optional<LocalDateTime> cierre(LocalDateTime ahora) {
        var c = configuracion();
        return matriculaAbierta(ahora) && !c.cierre().isBefore(ahora)
                ? Optional.of(c.matriculaFin().atTime(c.horaCierre())) : Optional.empty();
    }

    public List<FechaClave> fechas(LocalDate hoy) {
        var c = configuracion();
        return List.of(
                new FechaClave("Inicio de matrícula" + hora(c.horaApertura(), ConfiguracionCalendario.APERTURA_POR_DEFECTO),
                        c.matriculaInicio(), hoy),
                new FechaClave("Cierre de matrícula" + hora(c.horaCierre(), ConfiguracionCalendario.CIERRE_POR_DEFECTO),
                        c.matriculaFin(), hoy),
                new FechaClave("Último día de retiro", c.retiroLimite(), hoy),
                new FechaClave("Inicio de clases", c.clasesInicio(), hoy));
    }

    /** " · 10:00" si la hora no es la de siempre (abrir a medianoche, cerrar a las 23:59). */
    private static String hora(LocalTime hora, LocalTime porDefecto) {
        return hora.equals(porDefecto) ? "" : " · " + hora;
    }
}
