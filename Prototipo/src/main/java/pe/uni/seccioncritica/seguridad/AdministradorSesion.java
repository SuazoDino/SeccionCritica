package pe.uni.seccioncritica.seguridad;

import java.util.List;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

/** Administrador autenticado: accede solo a /admin. */
public class AdministradorSesion extends User {
    private final String nombre;

    public AdministradorSesion(String usuario, String nombre, String claveHash, boolean bloqueada) {
        super(usuario, claveHash, true, true, true, !bloqueada, List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        this.nombre = nombre;
    }

    public String nombre() { return nombre; }
}
