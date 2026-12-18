package pe.uni.seccioncritica.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.OcupacionSeccion;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.Sesion;
import pe.uni.seccioncritica.model.TipoSesion;

@Repository
public class SeccionRepository {
    private final JdbcClient db;

    public SeccionRepository(JdbcClient db) { this.db = db; }

    /** Bloquea la fila hasta el fin de la transacción; serializa el consumo de cupos de la sección. */
    public Optional<Seccion> bloquear(long id) {
        return db.sql("SELECT * FROM seccion WHERE id = ? FOR UPDATE").param(id).query(Seccion.class).optional();
    }

    public List<Seccion> deCursos(Collection<Long> cursoIds) {
        if (cursoIds.isEmpty()) return List.of();
        return db.sql("SELECT * FROM seccion WHERE curso_id IN (:ids) AND activo ORDER BY nombre")
                .param("ids", cursoIds).query(Seccion.class).list();
    }

    public List<Sesion> sesiones(long seccionId) {
        return db.sql("SELECT * FROM sesion WHERE seccion_id = ? ORDER BY dia, inicio")
                .param(seccionId).query(Sesion.class).list();
    }

    public List<Sesion> sesiones(Collection<Long> seccionIds) {
        if (seccionIds.isEmpty()) return List.of();
        return db.sql("SELECT * FROM sesion WHERE seccion_id IN (:ids) ORDER BY dia, inicio")
                .param("ids", seccionIds).query(Sesion.class).list();
    }

    /** Postcondición: se modificó exactamente una fila; si no, la transacción del comando se revierte. */
    public void ajustarCupo(long id, int delta) {
        int filas = db.sql("UPDATE seccion SET cupo_disponible = cupo_disponible + ? WHERE id = ?").params(delta, id).update();
        if (filas != 1)
            throw new IllegalStateException("Se esperaba ajustar el cupo de una sección y se afectaron " + filas);
    }

    /** Lectura sin bloqueo, para validar antes de abrir una operación más costosa. */
    public Optional<Seccion> buscar(long id) {
        return db.sql("SELECT * FROM seccion WHERE id = ?").param(id).query(Seccion.class).optional();
    }

    public List<OcupacionSeccion> ocupacion() {
        return db.sql("""
                SELECT s.id AS seccion_id, c.codigo, c.nombre AS curso, s.nombre AS seccion,
                       s.cupo_maximo, s.cupo_disponible,
                       (SELECT COUNT(*) FROM lista_espera e WHERE e.seccion_id = s.id) AS en_espera,
                       CASE WHEN s.activo AND c.activo THEN TRUE ELSE FALSE END AS activa, s.docente
                FROM seccion s JOIN curso c ON c.id = s.curso_id
                ORDER BY c.codigo, s.nombre""")
                .query(OcupacionSeccion.class).list();
    }

    public long crear(long cursoId, String nombre, int cupo, String docente) {
        long id = db.sql("SELECT nextval('seq_seccion')").query(Long.class).single();
        db.sql("INSERT INTO seccion (id, curso_id, nombre, cupo_maximo, cupo_disponible, docente) VALUES (?, ?, ?, ?, ?, ?)")
                .params(id, cursoId, nombre, cupo, cupo, docente).update();
        return id;
    }

    public void crearSesion(long seccionId, TipoSesion tipo, int dia, int inicio, int fin) {
        long id = db.sql("SELECT nextval('seq_sesion')").query(Long.class).single();
        db.sql("INSERT INTO sesion (id, seccion_id, tipo, dia, inicio, fin) VALUES (?, ?, ?, ?, ?, ?)")
                .params(id, seccionId, tipo.name(), dia, inicio, fin).update();
    }

    /** La sección y su curso están activos. Leerlo con la sección bloqueada evita carreras con su desactivación. */
    public boolean ofrecida(long id) {
        return db.sql("""
                SELECT COUNT(*) FROM seccion s JOIN curso c ON c.id = s.curso_id
                WHERE s.id = ? AND s.activo AND c.activo""")
                .param(id).query(Integer.class).single() > 0;
    }

    /** Bloquea todas las secciones del curso, en orden de id, hasta el fin de la transacción. */
    public List<Seccion> bloquearDeCurso(long cursoId) {
        return db.sql("SELECT * FROM seccion WHERE curso_id = ? ORDER BY id FOR UPDATE")
                .param(cursoId).query(Seccion.class).list();
    }

    public boolean activa(long id) {
        return db.sql("SELECT COUNT(*) FROM seccion WHERE id = ? AND activo").param(id).query(Integer.class).single() > 0;
    }

    public void cambiarActivo(long id, boolean activo) {
        db.sql("UPDATE seccion SET activo = ? WHERE id = ?").params(activo, id).update();
    }

    /** Todas las secciones del curso, activas o no. */
    public List<Long> idsDeCurso(long cursoId) {
        return db.sql("SELECT id FROM seccion WHERE curso_id = ? ORDER BY id").param(cursoId).query(Long.class).list();
    }

    /** La sección tiene matriculados, lista de espera o movimientos en algún historial. */
    public boolean tieneHistoria(long id) {
        return db.sql("""
                SELECT (SELECT COUNT(*) FROM matricula WHERE seccion_id = :s)
                     + (SELECT COUNT(*) FROM lista_espera WHERE seccion_id = :s)
                     + (SELECT COUNT(*) FROM historial WHERE seccion_id = :s)""")
                .param("s", id).query(Integer.class).single() > 0;
    }

    /** Borra la sección y su horario. Solo para secciones sin historia (ver {@link #tieneHistoria}). */
    public void eliminar(long id) {
        borrarSesiones(id);
        db.sql("DELETE FROM seccion WHERE id = ?").param(id).update();
    }

    public void renombrar(long id, String nombre, String docente) {
        db.sql("UPDATE seccion SET nombre = ?, docente = ? WHERE id = ?").params(nombre, docente, id).update();
    }

    public void borrarSesiones(long seccionId) {
        db.sql("DELETE FROM sesion WHERE seccion_id = ?").param(seccionId).update();
    }

    /** Otra sección del mismo curso ya usa ese nombre. */
    public boolean existeNombre(long cursoId, String nombre, long excepto) {
        return db.sql("SELECT COUNT(*) FROM seccion WHERE curso_id = ? AND UPPER(nombre) = UPPER(?) AND id <> ?")
                .params(cursoId, nombre, excepto).query(Integer.class).single() > 0;
    }

    public boolean existeNombre(long cursoId, String nombre) {
        return db.sql("SELECT COUNT(*) FROM seccion WHERE curso_id = ? AND UPPER(nombre) = UPPER(?)")
                .params(cursoId, nombre).query(Integer.class).single() > 0;
    }

    /** Cambia el cupo máximo conservando las vacantes ya ocupadas. La sección debe estar bloqueada. */
    public void cambiarCupoMaximo(long id, int cupoMaximo) {
        db.sql("UPDATE seccion SET cupo_disponible = cupo_disponible + (? - cupo_maximo), cupo_maximo = ? WHERE id = ?")
                .params(cupoMaximo, cupoMaximo, id).update();
    }

    /** Secciones con vacantes libres reservadas para su lista de espera, pendientes de asignar. */
    public List<Long> conVacantesReservadas() {
        return db.sql("""
                SELECT s.id FROM seccion s
                WHERE s.cupo_disponible > 0
                  AND EXISTS (SELECT 1 FROM lista_espera e WHERE e.seccion_id = s.id)
                ORDER BY s.id""")
                .query(Long.class).list();
    }
}
