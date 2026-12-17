package pe.uni.seccioncritica.model;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Una línea del historial del estudiante. */
public record Movimiento(OffsetDateTime fecha, String accion, String detalle, String codigo, String curso,
                         String seccion) {
    public static final ZoneId ZONA = ZoneId.of("America/Lima");
    private static final DateTimeFormatter FORMATO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    public String fechaTexto() { return fecha.atZoneSameInstant(ZONA).format(FORMATO); }

    public String etiqueta() {
        return switch (accion) {
            case Accion.MATRICULA -> "Matrícula";
            case Accion.RETIRO -> "Retiro";
            case Accion.ESPERA -> "Ingreso a lista de espera";
            case Accion.SALIDA_ESPERA -> "Salida de lista de espera";
            case Accion.ASIGNADA -> "Vacante asignada desde la lista de espera";
            case Accion.DESCARTADA -> "Retirado de la lista de espera";
            case Accion.CAMBIO -> "Cambio de sección";
            default -> accion;
        };
    }

    /** Tipos de movimiento tal como se guardan en la columna {@code accion}. */
    public static final class Accion {
        public static final String MATRICULA = "MATRICULA";
        public static final String RETIRO = "RETIRO";
        public static final String ESPERA = "ESPERA";
        public static final String SALIDA_ESPERA = "SALIDA_ESPERA";
        public static final String ASIGNADA = "ASIGNADA";
        public static final String DESCARTADA = "DESCARTADA";
        public static final String CAMBIO = "CAMBIO";

        private Accion() { }
    }
}
