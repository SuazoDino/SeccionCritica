package pe.uni.seccioncritica.exception;

/** El sistema académico respondió que el estudiante no está habilitado para matricularse (no es una caída). */
public class EstudianteNoHabilitadoException extends MatriculaRechazadaException {
    public EstudianteNoHabilitadoException(String motivo) {
        super(motivo == null || motivo.isBlank()
                ? "El sistema académico no te habilita para matricularte. Consulta con tu facultad."
                : motivo);
    }
}
