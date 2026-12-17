package pe.uni.seccioncritica.service.reglas;

import java.util.List;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.Sesion;

/**
 * Lo que se evalúa: un estudiante (su contexto) pidiendo una sección. Es el Parameter Object de las reglas.
 *
 * @param enEspera estudiantes en la lista de espera de la sección
 * @param origen   desde dónde se pide: cambia cómo se interpreta el cupo
 */
public record Solicitud(ContextoEstudiante contexto, Curso curso, Seccion seccion, List<Sesion> sesiones,
                        int enEspera, Origen origen) {

    public Solicitud { sesiones = List.copyOf(sesiones); }

    public enum Origen {
        /** El estudiante pide la sección desde la oferta: si hay fila, las vacantes son de la fila. */
        DIRECTA,
        /** La lista de espera le entrega la vacante: ya es su turno. */
        DESDE_ESPERA,
        /** Quiere entrar a la fila: el cupo no se exige, el resto de reglas sí. */
        UNIRSE_A_ESPERA,
        /**
         * Matrícula excepcional hecha por la coordinación: vale aunque la matrícula esté cerrada; cupo, lista de
         * espera, prerrequisito, créditos y cruces se exigen igual que a un pedido directo.
         */
        POR_COORDINACION
    }
}
