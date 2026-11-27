package pe.uni.seccioncritica.repository;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.Movimiento;

@Repository
public class HistorialRepository {
    private final JdbcClient db;

    public HistorialRepository(JdbcClient db) { this.db = db; }

    public void registrar(long estudianteId, long seccionId, String accion, String detalle) {
        db.sql("INSERT INTO historial (estudiante_id, seccion_id, accion, detalle) VALUES (?, ?, ?, ?)")
                .params(estudianteId, seccionId, accion, detalle).update();
    }

    /** Del más reciente al más antiguo. Se ordena por id (orden de inserción): la fecha es la de inicio de la transacción. */
    public List<Movimiento> deEstudiante(long estudianteId) {
        return db.sql("""
                SELECT h.fecha, h.accion, h.detalle, c.codigo, c.nombre AS curso, s.nombre AS seccion
                FROM historial h
                JOIN seccion s ON s.id = h.seccion_id
                JOIN curso c ON c.id = s.curso_id
                WHERE h.estudiante_id = ?
                ORDER BY h.id DESC""")
                .param(estudianteId).query(Movimiento.class).list();
    }
}
