package pe.uni.seccioncritica.service.reglas;

import static java.util.stream.Collectors.toMap;

import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import org.springframework.stereotype.Component;
import pe.uni.seccioncritica.exception.RecursoNoEncontradoException;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.Estudiante;
import pe.uni.seccioncritica.model.Inscripcion;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.Sesion;
import pe.uni.seccioncritica.repository.CursoRepository;
import pe.uni.seccioncritica.repository.EsperaRepository;
import pe.uni.seccioncritica.repository.EstudianteRepository;
import pe.uni.seccioncritica.repository.MatriculaRepository;
import pe.uni.seccioncritica.repository.SeccionRepository;

/** Arma, desde la base de datos, lo que las reglas evalúan. */
@Component
public class Solicitudes {
    private final EstudianteRepository estudiantes;
    private final MatriculaRepository matriculas;
    private final CursoRepository cursos;
    private final SeccionRepository secciones;
    private final EsperaRepository esperas;

    public Solicitudes(EstudianteRepository estudiantes, MatriculaRepository matriculas, CursoRepository cursos,
                       SeccionRepository secciones, EsperaRepository esperas) {
        this.estudiantes = estudiantes;
        this.matriculas = matriculas;
        this.cursos = cursos;
        this.secciones = secciones;
        this.esperas = esperas;
    }

    /** Situación del estudiante. Dentro de una matrícula se llama con el estudiante ya bloqueado. */
    public ContextoEstudiante contexto(Estudiante estudiante) {
        long id = estudiante.id();
        return new ContextoEstudiante(estudiante, new HashSet<>(estudiantes.aprobados(id)),
                matriculas.inscripciones(id).stream().collect(toMap(Inscripcion::cursoId, Function.identity())),
                matriculas.creditos(id), matriculas.agenda(id));
    }

    /** Solicitud completa leyendo el curso, las sesiones y la fila de la sección. */
    public Solicitud de(ContextoEstudiante contexto, Seccion seccion, Solicitud.Origen origen) {
        Curso curso = cursos.buscar(seccion.cursoId())
                .orElseThrow(() -> new RecursoNoEncontradoException("el curso", seccion.cursoId()));
        return new Solicitud(contexto, curso, seccion, secciones.sesiones(seccion.id()),
                esperas.cantidad(seccion.id()), origen);
    }

    /** Variante para la oferta, que ya tiene curso, sesiones y filas cargados en lote. */
    public Solicitud de(ContextoEstudiante contexto, Curso curso, Seccion seccion, List<Sesion> sesiones, int enEspera) {
        return new Solicitud(contexto, curso, seccion, sesiones, enEspera, Solicitud.Origen.DIRECTA);
    }
}
