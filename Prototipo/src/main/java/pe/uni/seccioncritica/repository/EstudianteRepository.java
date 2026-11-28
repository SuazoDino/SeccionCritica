package pe.uni.seccioncritica.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.AlumnoResumen;
import pe.uni.seccioncritica.model.Estudiante;

@Repository
public class EstudianteRepository {
    private final JdbcClient db;

    public EstudianteRepository(JdbcClient db) { this.db = db; }

    public List<Estudiante> listar() {
        return db.sql("SELECT * FROM estudiante ORDER BY id").query(Estudiante.class).list();
    }

    public Optional<Estudiante> buscar(long id) {
        return db.sql("SELECT * FROM estudiante WHERE id = ?").param(id).query(Estudiante.class).optional();
    }

    /** Bloquea la fila hasta el fin de la transacción; serializa las operaciones del mismo estudiante. */
    public Optional<Estudiante> bloquear(long id) {
        return db.sql("SELECT * FROM estudiante WHERE id = ? FOR UPDATE").param(id).query(Estudiante.class).optional();
    }

    public boolean aprobo(long estudianteId, long cursoId) {
        return db.sql("SELECT COUNT(*) FROM aprobado WHERE estudiante_id = ? AND curso_id = ?")
                .params(estudianteId, cursoId).query(Integer.class).single() > 0;
    }

    public boolean existeCodigo(String codigo) {
        return db.sql("SELECT COUNT(*) FROM estudiante WHERE UPPER(codigo) = UPPER(?)").param(codigo)
                .query(Integer.class).single() > 0;
    }

    public long crear(String codigo, String nombre, int maxCreditos, String carrera, int ciclo) {
        long id = db.sql("SELECT nextval('seq_estudiante')").query(Long.class).single();
        db.sql("INSERT INTO estudiante (id, nombre, codigo, max_creditos, carrera, ciclo) VALUES (?, ?, ?, ?, ?, ?)")
                .params(id, nombre, codigo, maxCreditos, carrera, ciclo).update();
        return id;
    }

    public List<AlumnoResumen> resumenes() {
        return db.sql("""
                SELECT e.id, e.codigo, e.nombre, e.max_creditos, c.correo,
                       CASE WHEN c.clave_hash IS NULL THEN FALSE ELSE TRUE END AS activa,
                       COALESCE((SELECT SUM(cu.creditos) FROM matricula m
                                 JOIN seccion s ON s.id = m.seccion_id
                                 JOIN curso cu ON cu.id = s.curso_id
                                 WHERE m.estudiante_id = e.id), 0) AS creditos
                FROM estudiante e LEFT JOIN cuenta c ON c.estudiante_id = e.id
                ORDER BY e.codigo""")
                .query(AlumnoResumen.class).list();
    }

    /**
     * Bloquea al estudiante solo si nadie más lo tiene bloqueado; si está ocupado devuelve vacío sin esperar.
     * Lo usa la lista de espera, que ya tiene bloqueada la sección: esperar aquí invertiría el orden
     * estudiante → sección y podría provocar un interbloqueo.
     */
    public Optional<Estudiante> bloquearSiLibre(long id) {
        return db.sql("SELECT * FROM estudiante WHERE id = ? FOR UPDATE SKIP LOCKED")
                .param(id).query(Estudiante.class).optional();
    }

    /** Cursos que el estudiante ya aprobó. */
    public List<Long> aprobados(long estudianteId) {
        return db.sql("SELECT curso_id FROM aprobado WHERE estudiante_id = ?").param(estudianteId).query(Long.class).list();
    }
}
