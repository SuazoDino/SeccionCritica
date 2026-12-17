package pe.uni.seccioncritica.model;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;

/** Una línea de la bitácora de la coordinación. */
public record RegistroBitacora(OffsetDateTime fecha, String usuario, String objeto, String accion, String detalle) {
    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public String fechaTexto() { return fecha.atZoneSameInstant(Movimiento.ZONA).format(FORMATO); }

    /** Tipos de objeto tal como se guardan en la columna {@code objeto}. */
    public static final class Objeto {
        public static final String CURSO = "CURSO";
        public static final String SECCION = "SECCION";
        public static final String ALUMNO = "ALUMNO";
        public static final String MATRICULA = "MATRICULA";
        public static final String CALENDARIO = "CALENDARIO";

        private Objeto() { }
    }
}
