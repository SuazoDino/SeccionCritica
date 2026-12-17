package pe.uni.seccioncritica.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.CursoAdmin;
import pe.uni.seccioncritica.model.CursoNoHabilitado;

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
                WHERE c.activo
                  AND NOT EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = :e AND a.curso_id = c.id)
                  AND (c.prerrequisito IS NULL
                       OR EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = :e AND a.curso_id = c.prerrequisito))
                ORDER BY c.electivo, c.ciclo, c.codigo""")
                .param("e", estudianteId).query(Curso.class).list();
    }

    /**
     * Cursos activos que el estudiante no aprobó y cuyo prerrequisito tampoco aprobó.
     * @param soloOfrecidos solo los que tienen alguna sección activa este período (lo que la oferta explica)
     */
    public List<CursoNoHabilitado> noHabilitadosPara(long estudianteId, boolean soloOfrecidos) {
        return db.sql("""
                SELECT c.codigo, c.nombre, c.creditos, p.codigo AS requisito_codigo, p.nombre AS requisito_nombre
                FROM curso c JOIN curso p ON p.id = c.prerrequisito
                WHERE c.activo
                  AND NOT EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = :e AND a.curso_id = c.id)
                  AND NOT EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = :e AND a.curso_id = p.id)
                """ + (soloOfrecidos ? "  AND EXISTS (SELECT 1 FROM seccion s WHERE s.curso_id = c.id AND s.activo)\n" : "")
                + "ORDER BY c.codigo")
                .param("e", estudianteId).query(CursoNoHabilitado.class).list();
    }

    /**
     * Alumno regular: da por aprobados los cursos obligatorios activos de los ciclos anteriores al suyo.
     * @return cuántos cursos se registraron como aprobados
     */
    public int aprobarCiclosAnteriores(long estudianteId, int ciclo) {
        return db.sql("""
                INSERT INTO aprobado (estudiante_id, curso_id)
                SELECT :e, c.id FROM curso c
                WHERE c.activo AND NOT c.electivo AND c.ciclo IS NOT NULL AND c.ciclo < :ciclo
                  AND NOT EXISTS (SELECT 1 FROM aprobado a WHERE a.estudiante_id = :e AND a.curso_id = c.id)""")
                .param("e", estudianteId).param("ciclo", ciclo).update();
    }

    public List<Curso> aprobadosPor(long estudianteId) {
        return db.sql("SELECT c.* FROM curso c JOIN aprobado a ON a.curso_id = c.id WHERE a.estudiante_id = ? ORDER BY c.codigo")
                .param(estudianteId).query(Curso.class).list();
    }

    public List<Curso> listar() {
        return db.sql("SELECT * FROM curso ORDER BY codigo").query(Curso.class).list();
    }

    /** Todos los cursos, activos e inactivos, con cuántos alumnos los tienen matriculados. */
    public List<CursoAdmin> listarAdmin() {
        return db.sql("""
                SELECT c.id, c.codigo, c.nombre, c.creditos, c.prerrequisito, c.activo,
                       (SELECT COUNT(*) FROM matricula m JOIN seccion s ON s.id = m.seccion_id
                        WHERE s.curso_id = c.id) AS matriculados
                FROM curso c ORDER BY c.codigo""")
                .query(CursoAdmin.class).list();
    }

    public Optional<CursoAdmin> buscarAdmin(long id) {
        return listarAdmin().stream().filter(c -> c.id() == id).findFirst();
    }

    public void actualizar(long id, String nombre, int creditos, Long prerrequisito) {
        db.sql("UPDATE curso SET nombre = ?, creditos = ?, prerrequisito = ? WHERE id = ?")
                .params(nombre, creditos, prerrequisito, id).update();
    }

    /** Otro curso lo exige o algún alumno lo tiene aprobado: borrarlo cambiaría la historia académica. */
    public boolean estaReferenciado(long id) {
        return db.sql("""
                SELECT (SELECT COUNT(*) FROM curso WHERE prerrequisito = :c)
                     + (SELECT COUNT(*) FROM aprobado WHERE curso_id = :c)""")
                .param("c", id).query(Integer.class).single() > 0;
    }

    public void eliminar(long id) {
        db.sql("DELETE FROM curso WHERE id = ?").param(id).update();
    }

    public void cambiarActivo(long id, boolean activo) {
        db.sql("UPDATE curso SET activo = ? WHERE id = ?").params(activo, id).update();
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
