package pe.uni.seccioncritica.repository;

import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.ConfiguracionCalendario;

/** Modo, fechas y horas del período de matrícula, en la única fila de la tabla calendario. */
@Repository
public class CalendarioRepository {
    private final JdbcClient db;

    public CalendarioRepository(JdbcClient db) { this.db = db; }

    public Optional<ConfiguracionCalendario> buscar() {
        return db.sql("SELECT modo, matricula_inicio, matricula_fin, retiro_limite, clases_inicio, hora_apertura, hora_cierre "
                + "FROM calendario WHERE id = 1")
                .query(ConfiguracionCalendario.class).optional();
    }

    /** Actualiza la fila o la crea la primera vez. */
    public void guardar(ConfiguracionCalendario c) {
        int filas = db.sql("""
                UPDATE calendario SET modo = ?, matricula_inicio = ?, matricula_fin = ?, retiro_limite = ?, clases_inicio = ?,
                       hora_apertura = ?, hora_cierre = ?
                WHERE id = 1""")
                .params(c.modo().name(), c.matriculaInicio(), c.matriculaFin(), c.retiroLimite(), c.clasesInicio(),
                        c.horaApertura(), c.horaCierre()).update();
        if (filas == 0)
            db.sql("""
                    INSERT INTO calendario (id, modo, matricula_inicio, matricula_fin, retiro_limite, clases_inicio,
                                            hora_apertura, hora_cierre)
                    VALUES (1, ?, ?, ?, ?, ?, ?, ?)""")
                    .params(c.modo().name(), c.matriculaInicio(), c.matriculaFin(), c.retiroLimite(), c.clasesInicio(),
                            c.horaApertura(), c.horaCierre()).update();
    }

    /** Vuelve a las fechas de la configuración (lo usan las pruebas). */
    public void borrar() {
        db.sql("DELETE FROM calendario").update();
    }
}
