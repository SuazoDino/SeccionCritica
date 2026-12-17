package pe.uni.seccioncritica.model;

import java.util.List;

/** Todo lo que el administrador ve de un alumno en su ficha. */
public record FichaAlumno(AlumnoResumen alumno, String carrera, int ciclo, boolean bloqueada,
                          List<Inscripcion> inscripciones, List<EsperaActiva> esperas, List<Movimiento> historial) {
    public FichaAlumno {
        inscripciones = List.copyOf(inscripciones);
        esperas = List.copyOf(esperas);
        historial = List.copyOf(historial);
    }
}
