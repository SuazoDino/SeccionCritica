package pe.uni.seccioncritica.model;

import java.util.List;

/**
 * Todo lo que muestra la página de inicio del estudiante.
 * @param minutoActual   minutos desde las 00:00 en Lima, para marcar clases terminadas o en curso
 * @param proximaClase   siguiente clase de la semana, o {@code null} si no tiene cursos
 * @param cuandoProxima  "Hoy", "Mañana" o el día de la semana de la próxima clase
 */
public record Inicio(Estudiante estudiante, int creditos, String fechaHoy, int minutoActual,
                     List<Inscripcion> cursos, List<EventoAgenda> clasesHoy,
                     EventoAgenda proximaClase, String cuandoProxima,
                     String estadoMatricula, boolean matriculaAbierta,
                     List<Aviso> avisos, List<FechaClave> calendario, List<Movimiento> recientes) {
    public Inicio {
        cursos = List.copyOf(cursos);
        clasesHoy = List.copyOf(clasesHoy);
        avisos = List.copyOf(avisos);
        calendario = List.copyOf(calendario);
        recientes = List.copyOf(recientes);
    }
    public int creditosLibres() { return Math.max(0, estudiante.maxCreditos() - creditos); }

    public int porcentajeCreditos() { return Math.round(100f * creditos / estudiante.maxCreditos()); }
}
