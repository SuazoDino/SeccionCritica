package pe.uni.seccioncritica.repository;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.RegistroBitacora;

@Repository
public class BitacoraRepository {
    private final JdbcClient db;

    public BitacoraRepository(JdbcClient db) { this.db = db; }

    public void registrar(String usuario, String objeto, String accion, String detalle) {
        db.sql("INSERT INTO bitacora (usuario, objeto, accion, detalle) VALUES (?, ?, ?, ?)")
                .params(usuario, objeto, accion, detalle).update();
    }

    /** Del más reciente al más antiguo. */
    public List<RegistroBitacora> recientes(int limite) {
        return db.sql("SELECT fecha, usuario, objeto, accion, detalle FROM bitacora ORDER BY id DESC FETCH FIRST :n ROWS ONLY")
                .param("n", limite).query(RegistroBitacora.class).list();
    }
}
