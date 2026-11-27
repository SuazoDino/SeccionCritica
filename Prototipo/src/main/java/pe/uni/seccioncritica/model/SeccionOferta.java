package pe.uni.seccioncritica.model;

import java.util.List;

/**
 * Sección tal como se ofrece a un estudiante.
 * @param enEspera        estudiantes en la lista de espera de la sección
 * @param posicionEspera  lugar del estudiante en esa lista, o {@code null} si no está esperando
 */
public record SeccionOferta(Seccion seccion, List<Sesion> sesiones, int enEspera, Integer posicionEspera) {
    public SeccionOferta(Seccion seccion, List<Sesion> sesiones) { this(seccion, sesiones, 0, null); }

    public boolean esperando() { return posicionEspera != null; }

    /** Se puede matricular directo: hay vacantes y nadie espera por ellas. */
    public boolean abierta() { return !seccion.agotada() && enEspera == 0; }
}
