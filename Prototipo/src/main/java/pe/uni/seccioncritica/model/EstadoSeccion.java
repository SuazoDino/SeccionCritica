package pe.uni.seccioncritica.model;

/**
 * Qué puede hacer el estudiante con una sección de la oferta. Lo calculan las mismas reglas que validan la
 * matrícula ({@code ReglaMatricula}), para mostrarlo antes de que haga clic; el servidor las vuelve a exigir.
 */
public enum EstadoSeccion {
    /** Puede matricularse ahora. */
    DISPONIBLE("Disponible"),
    /** Es la sección en la que está matriculado. */
    MATRICULADO("Tu sección"),
    /** Está matriculado en otra sección del mismo curso y no podría cambiarse a esta (el motivo lo explica). */
    OTRA_SECCION("Ya matriculado"),
    /** Está matriculado en otra sección del mismo curso y puede cambiarse a esta sin perder su vacante. */
    CAMBIO_POSIBLE("Puedes cambiarte"),
    /** Ya aprobó el curso (la oferta normalmente lo oculta). */
    YA_APROBADO("Curso aprobado"),
    /** Le falta aprobar el prerrequisito (la oferta normalmente lo oculta). */
    PRERREQUISITO("Prerrequisito pendiente"),
    /** Está en la lista de espera de esta sección. */
    EN_ESPERA("En lista de espera"),
    /** Sumaría más créditos de los permitidos. */
    EXCEDE_CREDITOS("Excede tus créditos"),
    /** Su práctica cruza con una práctica ya matriculada. */
    CRUCE("Cruce de horario"),
    /** Sin vacantes (o reservadas para la fila): puede unirse a la lista de espera. */
    LLENA("Sin vacantes"),
    /** Fuera de las fechas de matrícula del período. */
    FUERA_DE_PLAZO("Matrícula cerrada");

    private final String titulo;

    EstadoSeccion(String titulo) { this.titulo = titulo; }

    public String titulo() { return titulo; }
}
