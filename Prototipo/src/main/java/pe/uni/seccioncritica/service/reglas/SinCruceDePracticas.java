package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;
import pe.uni.seccioncritica.exception.CruceDeHorarioException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/** La práctica de la sección no puede cruzarse con otra práctica ya matriculada (la teoría sí puede). */
class SinCruceDePracticas implements ReglaMatricula {
    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        for (var nueva : s.sesiones())
            for (var actual : s.contexto().agenda())
                if (nueva.cruzaPracticaCon(actual))
                    return Optional.of(new Impedimento(EstadoSeccion.CRUCE,
                            "Su práctica cruza con la de " + actual.curso() + " (" + actual.horario() + ").",
                            new CruceDeHorarioException(s.curso().nombre(), actual.curso(), nueva, actual)));
        return Optional.empty();
    }
}
