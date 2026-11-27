package pe.uni.seccioncritica.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.Administrador;

@Repository
public class AdministradorRepository {
    private final JdbcClient db;

    public AdministradorRepository(JdbcClient db) { this.db = db; }

    public Optional<Administrador> buscarPorUsuario(String usuario) {
        return db.sql("""
                SELECT id, usuario, nombre, clave_hash,
                       CASE WHEN bloqueada_hasta > CURRENT_TIMESTAMP THEN TRUE ELSE FALSE END AS bloqueada
                FROM administrador WHERE LOWER(usuario) = LOWER(?)""")
                .param(usuario).query(Administrador.class).optional();
    }

    public void crear(String usuario, String nombre, String claveHash) {
        db.sql("INSERT INTO administrador (usuario, nombre, clave_hash) VALUES (?, ?, ?)")
                .params(usuario, nombre, claveHash).update();
    }

    /** Mismo bloqueo por intentos que las cuentas de estudiante. */
    public void registrarFallo(String usuario, int intentosMaximos, int minutosBloqueo) {
        db.sql("""
                UPDATE administrador SET
                    bloqueada_hasta = CASE WHEN intentos_fallidos + 1 >= :maximo
                        THEN CURRENT_TIMESTAMP + CAST(:minutos AS INTEGER) * INTERVAL '1' MINUTE ELSE bloqueada_hasta END,
                    intentos_fallidos = CASE WHEN intentos_fallidos + 1 >= :maximo THEN 0 ELSE intentos_fallidos + 1 END
                WHERE LOWER(usuario) = LOWER(:usuario)""")
                .param("maximo", intentosMaximos).param("minutos", minutosBloqueo).param("usuario", usuario)
                .update();
    }

    public void registrarAccesoCorrecto(String usuario) {
        db.sql("""
                UPDATE administrador SET intentos_fallidos = 0, bloqueada_hasta = NULL
                WHERE LOWER(usuario) = LOWER(?) AND (intentos_fallidos > 0 OR bloqueada_hasta IS NOT NULL)""")
                .param(usuario).update();
    }

    public List<Administrador> listar() {
        return db.sql("""
                SELECT id, usuario, nombre, clave_hash, FALSE AS bloqueada FROM administrador ORDER BY usuario""")
                .query(Administrador.class).list();
    }
}
