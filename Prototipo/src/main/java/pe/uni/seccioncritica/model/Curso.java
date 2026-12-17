package pe.uni.seccioncritica.model;

/**
 * Curso del plan. {@code ciclo} es el ciclo del plan de estudios (nulo si no tiene uno, como los electivos).
 */
public record Curso(long id, String codigo, String nombre, int creditos, Long prerrequisito, Integer ciclo,
                    boolean electivo) {
    public Curso(long id, String codigo, String nombre, int creditos, Long prerrequisito) {
        this(id, codigo, nombre, creditos, prerrequisito, null, false);
    }

    public boolean tienePrerrequisito() { return prerrequisito != null; }
}
