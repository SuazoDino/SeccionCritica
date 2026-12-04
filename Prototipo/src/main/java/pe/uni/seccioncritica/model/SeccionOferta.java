package pe.uni.seccioncritica.model;

import java.util.List;

/**
 * Sección tal como se ofrece a un estudiante.
 * @param enEspera        estudiantes en la lista de espera de la sección
 * @param posicionEspera  lugar del estudiante en esa lista, o {@code null} si no está esperando
 * @param estado          qué puede hacer el estudiante con esta sección
 * @param motivo          explicación breve del estado cuando impide matricularse, o {@code null}
 */
public record SeccionOferta(Seccion seccion, List<Sesion> sesiones, int enEspera, Integer posicionEspera,
                            EstadoSeccion estado, String motivo) {
    public SeccionOferta { sesiones = List.copyOf(sesiones); }
    public SeccionOferta(Seccion seccion, List<Sesion> sesiones) {
        this(seccion, sesiones, 0, null, seccion.agotada() ? EstadoSeccion.LLENA : EstadoSeccion.DISPONIBLE, null);
    }

    public boolean esperando() { return posicionEspera != null; }

    /** Se puede matricular directo: hay vacantes y nadie espera por ellas. */
    public boolean abierta() { return !seccion.agotada() && enEspera == 0; }

    /** "Últimas vacantes": ya hay matriculados y queda una sola vacante o a lo más la cuarta parte del cupo. */
    public boolean pocasVacantes() {
        int libres = seccion.cupoDisponible();
        return abierta() && libres < seccion.cupoMaximo() && (libres == 1 || libres * 4 <= seccion.cupoMaximo());
    }

    /** Porcentaje ocupado, para la barra de vacantes. */
    public int ocupacion() {
        return Math.round(100f * (seccion.cupoMaximo() - seccion.cupoDisponible()) / seccion.cupoMaximo());
    }
}
