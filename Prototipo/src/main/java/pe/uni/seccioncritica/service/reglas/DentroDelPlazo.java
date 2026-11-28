package pe.uni.seccioncritica.service.reglas;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/**
 * Solo se pide matrícula o lista de espera dentro de las fechas del calendario académico. La asignación desde
 * la lista de espera sí ocurre después del cierre: el estudiante pidió a tiempo.
 */
class DentroDelPlazo implements ReglaMatricula {
    private final LocalDate inicio;
    private final LocalDate fin;
    private final Clock reloj;

    DentroDelPlazo(LocalDate inicio, LocalDate fin, Clock reloj) {
        this.inicio = inicio;
        this.fin = fin;
        this.reloj = reloj;
    }

    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        var hoy = LocalDate.now(reloj);
        if (s.origen() == Solicitud.Origen.DESDE_ESPERA || (!hoy.isBefore(inicio) && !hoy.isAfter(fin)))
            return Optional.empty();
        var mensaje = hoy.isBefore(inicio)
                ? "La matrícula aún no empieza: abre el " + inicio + "."
                : "La matrícula cerró el " + fin + ".";
        return Optional.of(new Impedimento(EstadoSeccion.FUERA_DE_PLAZO, mensaje, new MatriculaRechazadaException(mensaje)));
    }
}
