package pe.uni.seccioncritica.model;

/** Cómo decide la coordinación si la matrícula está abierta. */
public enum ModoMatricula {
    SEGUN_CALENDARIO("Según el calendario", "Abre y cierra sola en las fechas de matrícula."),
    ABIERTA("Abierta", "Los alumnos pueden matricularse hoy, sin importar las fechas."),
    CERRADA("Cerrada", "Nadie puede matricularse ni entrar a una lista de espera. Los retiros siguen permitidos.");

    private final String etiqueta;
    private final String descripcion;

    ModoMatricula(String etiqueta, String descripcion) {
        this.etiqueta = etiqueta;
        this.descripcion = descripcion;
    }

    public String etiqueta() { return etiqueta; }
    public String descripcion() { return descripcion; }
}
