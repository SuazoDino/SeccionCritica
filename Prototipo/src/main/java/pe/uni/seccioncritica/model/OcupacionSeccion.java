package pe.uni.seccioncritica.model;

/** Fila del panel de administración: cuántas vacantes de la sección están ocupadas y cuántos esperan. */
public record OcupacionSeccion(long seccionId, String codigo, String curso, String seccion,
                               int cupoMaximo, int cupoDisponible, int enEspera, boolean activa) {
    public int ocupados() { return cupoMaximo - cupoDisponible; }

    public int porcentaje() { return Math.round(100f * ocupados() / cupoMaximo); }

    public boolean llena() { return cupoDisponible == 0; }
}
