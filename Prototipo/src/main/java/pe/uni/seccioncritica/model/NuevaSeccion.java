package pe.uni.seccioncritica.model;

/**
 * Datos del formulario "Nueva sección". Las horas llegan como texto HH:MM desde un campo de hora.
 * La práctica es opcional: si no se indica día, la sección solo tiene teoría. El docente también es opcional.
 */
public record NuevaSeccion(Long cursoId, String nombre, Integer cupo,
                           Integer teoriaDia, String teoriaInicio, String teoriaFin,
                           Integer practicaDia, String practicaInicio, String practicaFin, String docente) {
}
