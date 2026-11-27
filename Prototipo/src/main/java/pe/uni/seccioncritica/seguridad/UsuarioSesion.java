package pe.uni.seccioncritica.seguridad;

import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

/** Estudiante autenticado. Los controladores toman de aquí el estudiante, nunca de un parámetro de la URL. */
public class UsuarioSesion extends User {
    private final long estudianteId;

    public UsuarioSesion(long estudianteId, String codigo, String claveHash) {
        this(estudianteId, codigo, claveHash, true, false);
    }

    /**
     * @param activa    falso si el estudiante aún no creó su contraseña (Spring Security rechaza con DisabledException)
     * @param bloqueada verdadero durante el bloqueo por intentos fallidos (rechazo con LockedException)
     */
    public UsuarioSesion(long estudianteId, String codigo, String claveHash, boolean activa, boolean bloqueada) {
        super(codigo, claveHash == null ? "" : claveHash, activa, true, true, !bloqueada,
                List.of(new SimpleGrantedAuthority("ROLE_ESTUDIANTE")));
        this.estudianteId = estudianteId;
    }

    public long estudianteId() { return estudianteId; }
}
