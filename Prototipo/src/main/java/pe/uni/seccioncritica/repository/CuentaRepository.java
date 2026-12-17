package pe.uni.seccioncritica.repository;

import java.time.OffsetDateTime;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pe.uni.seccioncritica.model.Cuenta;

@Repository
public class CuentaRepository {
    private final JdbcClient db;

    public CuentaRepository(JdbcClient db) { this.db = db; }

    private static final String SELECCION = """
            SELECT c.estudiante_id, e.codigo, e.nombre, c.correo, c.clave_hash,
                   CASE WHEN c.bloqueada_hasta > CURRENT_TIMESTAMP THEN TRUE ELSE FALSE END AS bloqueada
            FROM cuenta c
            JOIN estudiante e ON e.id = c.estudiante_id
            """;

    /**
     * El código no distingue mayúsculas: 20230001a y 20230001A son la misma cuenta. Un alumno desactivado
     * no aparece: no puede iniciar sesión ni pedir un enlace.
     */
    public Optional<Cuenta> buscarPorCodigo(String codigo) {
        return db.sql(SELECCION + "WHERE UPPER(e.codigo) = UPPER(?) AND e.activo").param(codigo).query(Cuenta.class).optional();
    }

    public Optional<Cuenta> buscar(long estudianteId) {
        return db.sql(SELECCION + "WHERE c.estudiante_id = ?").param(estudianteId).query(Cuenta.class).optional();
    }

    /** Guarda la contraseña nueva y levanta cualquier bloqueo: quien la cambia demostró ser el titular. */
    public void cambiarClave(long estudianteId, String claveHash) {
        db.sql("UPDATE cuenta SET clave_hash = ?, intentos_fallidos = 0, bloqueada_hasta = NULL WHERE estudiante_id = ?")
                .params(claveHash, estudianteId).update();
    }

    /**
     * Suma un intento fallido en una sola sentencia (sin carreras entre instancias). Al llegar al máximo
     * bloquea la cuenta y reinicia el contador. Un código inexistente no modifica nada.
     */
    public void registrarFallo(String codigo, int intentosMaximos, int minutosBloqueo) {
        db.sql("""
                UPDATE cuenta SET
                    bloqueada_hasta = CASE WHEN intentos_fallidos + 1 >= :maximo
                        THEN CURRENT_TIMESTAMP + CAST(:minutos AS INTEGER) * INTERVAL '1' MINUTE ELSE bloqueada_hasta END,
                    intentos_fallidos = CASE WHEN intentos_fallidos + 1 >= :maximo THEN 0 ELSE intentos_fallidos + 1 END
                WHERE estudiante_id = (SELECT id FROM estudiante WHERE UPPER(codigo) = UPPER(:codigo))""")
                .param("maximo", intentosMaximos).param("minutos", minutosBloqueo).param("codigo", codigo)
                .update();
    }

    public void registrarAccesoCorrecto(String codigo) {
        db.sql("""
                UPDATE cuenta SET intentos_fallidos = 0, bloqueada_hasta = NULL
                WHERE estudiante_id = (SELECT id FROM estudiante WHERE UPPER(codigo) = UPPER(?))
                  AND (intentos_fallidos > 0 OR bloqueada_hasta IS NOT NULL)""")
                .param(codigo).update();
    }

    public void registrarRecuperacion(String tokenHash, long estudianteId, OffsetDateTime expira) {
        db.sql("INSERT INTO recuperacion (token_hash, estudiante_id, expira) VALUES (?, ?, ?)")
                .params(tokenHash, estudianteId, expira).update();
    }

    /** Invalida los enlaces pendientes: solo el último enlace enviado sirve. */
    public void anularRecuperaciones(long estudianteId) {
        db.sql("UPDATE recuperacion SET usado = TRUE WHERE estudiante_id = ? AND NOT usado").param(estudianteId).update();
    }

    public boolean recuperacionVigente(String tokenHash, OffsetDateTime ahora) {
        return db.sql("SELECT COUNT(*) FROM recuperacion WHERE token_hash = ? AND NOT usado AND expira > ?")
                .params(tokenHash, ahora).query(Integer.class).single() > 0;
    }

    /**
     * Marca el enlace como usado y devuelve su estudiante. El UPDATE condicional bloquea la fila:
     * si dos pestañas envían el mismo enlace a la vez, solo una lo consume.
     */
    public Optional<Long> consumirRecuperacion(String tokenHash, OffsetDateTime ahora) {
        int consumidos = db.sql("UPDATE recuperacion SET usado = TRUE WHERE token_hash = ? AND NOT usado AND expira > ?")
                .params(tokenHash, ahora).update();
        if (consumidos == 0) return Optional.empty();
        return db.sql("SELECT estudiante_id FROM recuperacion WHERE token_hash = ?")
                .param(tokenHash).query(Long.class).optional();
    }

    /** Levanta el bloqueo por intentos fallidos. */
    public void desbloquear(long estudianteId) {
        db.sql("UPDATE cuenta SET intentos_fallidos = 0, bloqueada_hasta = NULL WHERE estudiante_id = ?")
                .param(estudianteId).update();
    }

    public void cambiarCorreo(long estudianteId, String correo) {
        db.sql("UPDATE cuenta SET correo = ? WHERE estudiante_id = ?").params(correo, estudianteId).update();
    }

    /** Otra cuenta ya usa ese correo. */
    public boolean existeCorreo(String correo, long excepto) {
        return db.sql("SELECT COUNT(*) FROM cuenta WHERE LOWER(correo) = LOWER(?) AND estudiante_id <> ?")
                .params(correo, excepto).query(Integer.class).single() > 0;
    }

    public boolean existeCorreo(String correo) {
        return db.sql("SELECT COUNT(*) FROM cuenta WHERE LOWER(correo) = LOWER(?)").param(correo)
                .query(Integer.class).single() > 0;
    }

    /** Cuenta sin contraseña: el estudiante la crea con el enlace de activación. */
    public void crearPendiente(long estudianteId, String correo) {
        db.sql("INSERT INTO cuenta (estudiante_id, correo) VALUES (?, ?)").params(estudianteId, correo).update();
    }
}
