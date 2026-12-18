package pe.uni.seccioncritica.model;

/** Nombre, docente y horario de una sección. La práctica es opcional: sin día, la sección solo tiene teoría. */
public record EdicionSeccion(String nombre,
                             Integer teoriaDia, String teoriaInicio, String teoriaFin,
                             Integer practicaDia, String practicaInicio, String practicaFin, String docente) {
}
