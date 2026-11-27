package pe.uni.seccioncritica.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.Curso;

@Repository
public class CursoRepository {
    private final JdbcClient db;

    public CursoRepository(JdbcClient db) { this.db = db; }

    public Optional<Curso> buscar(long id) {
        return db.sql("SELECT * FROM curso WHERE id = ?").param(id).query(Curso.class).optional();
    }

    /** Cursos que el estudiante aún no aprueba y cuyo prerrequisito, si lo hay, ya aprobó. */
    public List<Curso> habilitadosPara(long estudianteId) {
        return db.sql("""
                SELECT c.* FROM curso c
                WHERE NOT EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = :e AND a.curso_id = c.id)
                  AND (c.prerrequisito IS NULL
                       OR EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = :e AND a.curso_id = c.prerrequisito))
                ORDER BY c.codigo""")
                .param("e", estudianteId).query(Curso.class).list();
    }

    public List<Curso> listar() {
        return db.sql("SELECT * FROM curso ORDER BY codigo").query(Curso.class).list();
    }

    public boolean existeCodigo(String codigo) {
        return db.sql("SELECT COUNT(*) FROM curso WHERE UPPER(codigo) = UPPER(?)").param(codigo)
                .query(Integer.class).single() > 0;
    }

    public long crear(String codigo, String nombre, int creditos, Long prerrequisito) {
        long id = db.sql("SELECT nextval('seq_curso')").query(Long.class).single();
        db.sql("INSERT INTO curso (id, codigo, nombre, creditos, prerrequisito) VALUES (?, ?, ?, ?, ?)")
                .params(id, codigo, nombre, creditos, prerrequisito).update();
        return id;
    }
}
