package pe.uni.seccioncritica.model;

/**
 * Qué puede hacer el estudiante con una sección de la oferta. Se calcula con las mismas reglas que valida
 * la matrícula, para mostrarlo antes de que haga clic; el servidor las vuelve a exigir al confirmar.
 */
public enum EstadoSeccion {
    /** Puede matricularse ahora. */
    DISPONIBLE,
    /** Es la sección en la que está matriculado. */
    MATRICULADO,
    /** Está matriculado en otra sección del mismo curso. */
    OTRA_SECCION,
    /** Está en la lista de espera de esta sección. */
    EN_ESPERA,
    /** Sumaría más créditos de los permitidos. */
    EXCEDE_CREDITOS,
    /** Su práctica cruza con una práctica ya matriculada. */
    CRUCE,
    /** Sin vacantes (o reservadas para la fila): puede unirse a la lista de espera. */
    LLENA
}
