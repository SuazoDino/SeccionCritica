package pe.uni.seccioncritica.seguridad;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import pe.uni.seccioncritica.repository.AdministradorRepository;
import pe.uni.seccioncritica.repository.CuentaRepository;

/** El mismo formulario sirve a estudiantes (código) y administradores (usuario). */
@Service
public class DetalleUsuarios implements UserDetailsService {
    private final CuentaRepository cuentas;
    private final AdministradorRepository administradores;

    public DetalleUsuarios(CuentaRepository cuentas, AdministradorRepository administradores) {
        this.cuentas = cuentas;
        this.administradores = administradores;
    }

    @Override
    public UserDetails loadUserByUsername(String usuario) {
        var buscado = usuario.strip();
        return cuentas.buscarPorCodigo(buscado)
                .<UserDetails>map(c -> new UsuarioSesion(c.estudianteId(), c.codigo(), c.claveHash(), c.activa(), c.bloqueada()))
                .or(() -> administradores.buscarPorUsuario(buscado)
                        .map(a -> new AdministradorSesion(a.usuario(), a.nombre(), a.claveHash(), a.bloqueada())))
                .orElseThrow(() -> new UsernameNotFoundException("Usuario no registrado"));
    }
}
