package pe.uni.seccioncritica.service.reglas;

import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Las reglas de matrícula, en el orden en que se informan (el primer impedimento es el que ve el estudiante).
 * Es la única fuente de verdad: la usan la matrícula, la lista de espera y la oferta.
 */
@Component
public class ReglasMatricula {
    private final List<ReglaMatricula> reglas;

    @Autowired
    public ReglasMatricula(PlazoMatricula plazo) {
        this(new DentroDelPlazo(plazo, Clock.system(ZoneId.of("America/Lima"))));
    }

    /** @param plazo regla de apertura de la matrícula, o {@code null} para evaluar solo las demás reglas */
    ReglasMatricula(ReglaMatricula plazo) {
        var lista = new ArrayList<ReglaMatricula>();
        if (plazo != null) lista.add(plazo);
        lista.addAll(List.of(new CursoNoAprobado(), new UnaSeccionPorCurso(), new CupoDisponible(),
                new PrerrequisitoAprobado(), new LimiteDeCreditos(), new SinCruceDePracticas()));
        this.reglas = List.copyOf(lista);
    }

    /** Lanza el primer impedimento como excepción; no hace nada si se cumplen todas. */
    public void exigir(Solicitud solicitud) {
        var impedimento = primero(solicitud);
        if (impedimento.isPresent()) throw impedimento.get().excepcion();
    }

    public Optional<Impedimento> primero(Solicitud solicitud) {
        return reglas.stream().map(r -> r.evaluar(solicitud)).flatMap(Optional::stream).findFirst();
    }

    /**
     * Para la oferta: si la sección está llena pero el estudiante tampoco podría tomarla por otra regla
     * (créditos, cruce), se muestra esa otra, porque ni siquiera podría esperar una vacante.
     */
    public Optional<Impedimento> paraLaOferta(Solicitud solicitud) {
        Impedimento sinCupo = null;
        for (var regla : reglas) {
            var impedimento = regla.evaluar(solicitud);
            if (impedimento.isEmpty()) continue;
            if (!(regla instanceof CupoDisponible)) return impedimento;
            sinCupo = impedimento.get();
        }
        return Optional.ofNullable(sinCupo);
    }

    public int cantidad() { return reglas.size(); }
}
