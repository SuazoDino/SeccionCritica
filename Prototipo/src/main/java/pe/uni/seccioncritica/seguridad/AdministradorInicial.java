package pe.uni.seccioncritica.seguridad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import pe.uni.seccioncritica.repository.AdministradorRepository;

/**
 * Crea el primer administrador al desplegar en la nube, a partir de ADMIN_USUARIO y ADMIN_CLAVE.
 * Si ya existe no lo modifica: la variable puede quedarse configurada sin pisar un cambio de contraseña.
 */
@Component
public class AdministradorInicial {
    private static final Logger log = LoggerFactory.getLogger(AdministradorInicial.class);

    private final AdministradorRepository administradores;
    private final PasswordEncoder codificador;
    private final String usuario;
    private final String clave;

    public AdministradorInicial(AdministradorRepository administradores, PasswordEncoder codificador,
                                @Value("${seccioncritica.admin.usuario:}") String usuario,
                                @Value("${seccioncritica.admin.clave:}") String clave) {
        this.administradores = administradores;
        this.codificador = codificador;
        this.usuario = usuario.strip();
        this.clave = clave;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void crearSiFalta() {
        if (usuario.isEmpty() || clave.isEmpty()) return;
        // Mejor no arrancar que quedar sin administrador: el error se ve en los registros del despliegue.
        if (clave.length() < 12)
            throw new IllegalStateException("ADMIN_CLAVE debe tener al menos 12 caracteres.");
        if (administradores.buscarPorUsuario(usuario).isPresent()) return;
        administradores.crear(usuario, "Administrador", codificador.encode(clave));
        log.info("evento=administrador_creado usuario={}", usuario);
    }
}
