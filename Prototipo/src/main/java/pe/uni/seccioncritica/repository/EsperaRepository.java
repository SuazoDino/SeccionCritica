package pe.uni.seccioncritica.repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.EsperaActiva;
import pe.uni.seccioncritica.model.Estudiante;

/** Lista de espera por sección, atendida en orden de llegada. */
@Repository
public class EsperaRepository {
    private final JdbcClient db;

    public EsperaRepository(JdbcClient db) { this.db = db; }

    public void unir(long estudianteId, long seccionId) {
        db.sql("INSERT INTO lista_espera (estudiante_id, seccion_id) VALUES (?, ?)")
                .params(estudianteId, seccionId).update();
    }

    /** @return {@code true} si el estudiante estaba en la lista y se quitó. */
    public boolean quitar(long estudianteId, long seccionId) {
        return db.sql("DELETE FROM lista_espera WHERE estudiante_id = ? AND seccion_id = ?")
                .params(estudianteId, seccionId).update() > 0;
    }

    /** Al matricularse en un curso deja de esperar en las demás secciones de ese curso. */
    public List<Long> quitarDelCurso(long estudianteId, long cursoId) {
        var secciones = db.sql("""
                SELECT e.seccion_id FROM lista_espera e JOIN seccion s ON s.id = e.seccion_id
                WHERE e.estudiante_id = ? AND s.curso_id = ?""")
                .params(estudianteId, cursoId).query(Long.class).list();
        secciones.forEach(s -> quitar(estudianteId, s));
        return secciones;
    }

    public boolean esperaEnCurso(long estudianteId, long cursoId) {
        return db.sql("""
                SELECT COUNT(*) FROM lista_espera e JOIN seccion s ON s.id = e.seccion_id
                WHERE e.estudiante_id = ? AND s.curso_id = ?""")
                .params(estudianteId, cursoId).query(Integer.class).single() > 0;
    }

    /** Siguiente estudiante en la fila de la sección. */
    public Optional<Long> primero(long seccionId) {
        return db.sql("SELECT estudiante_id FROM lista_espera WHERE seccion_id = ? ORDER BY id FETCH FIRST 1 ROWS ONLY")
                .param(seccionId).query(Long.class).optional();
    }

    /** Lugar del estudiante en cada sección donde espera: seccionId → posición (1 = el siguiente). */
    public Map<Long, Integer> posiciones(long estudianteId) {
        return db.sql("""
                SELECT e.seccion_id,
                       (SELECT COUNT(*) FROM lista_espera x WHERE x.seccion_id = e.seccion_id AND x.id <= e.id) AS posicion
                FROM lista_espera e WHERE e.estudiante_id = ?""")
                .param(estudianteId)
                .query((rs, i) -> Map.entry(rs.getLong(1), rs.getInt(2))).list()
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Cuántos esperan en cada sección que tiene fila: seccionId → cantidad. */
    public Map<Long, Integer> cantidades() {
        return db.sql("SELECT seccion_id, COUNT(*) FROM lista_espera GROUP BY seccion_id")
                .query((rs, i) -> Map.entry(rs.getLong(1), rs.getInt(2))).list()
                .stream().collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public List<Estudiante> deSeccion(long seccionId) {
        return db.sql("""
                SELECT st.* FROM lista_espera e JOIN estudiante st ON st.id = e.estudiante_id
                WHERE e.seccion_id = ? ORDER BY e.id""")
                .param(seccionId).query(Estudiante.class).list();
    }

    public boolean hayEspera(long seccionId) {
        return db.sql("SELECT COUNT(*) FROM lista_espera WHERE seccion_id = ?").param(seccionId)
                .query(Integer.class).single() > 0;
    }

    public List<EsperaActiva> deEstudiante(long estudianteId) {
        return db.sql("""
                SELECT c.codigo, c.nombre AS curso, s.nombre AS seccion,
                       (SELECT COUNT(*) FROM lista_espera x WHERE x.seccion_id = e.seccion_id AND x.id <= e.id) AS posicion
                FROM lista_espera e
                JOIN seccion s ON s.id = e.seccion_id
                JOIN curso c ON c.id = s.curso_id
                WHERE e.estudiante_id = ?
                ORDER BY e.id""")
                .param(estudianteId).query(EsperaActiva.class).list();
    }

    public int delEstudiante(long estudianteId) {
        return db.sql("SELECT COUNT(*) FROM lista_espera WHERE estudiante_id = ?").param(estudianteId).query(Integer.class).single();
    }

    public int cantidad(long seccionId) {
        return db.sql("SELECT COUNT(*) FROM lista_espera WHERE seccion_id = ?").param(seccionId).query(Integer.class).single();
    }
}
