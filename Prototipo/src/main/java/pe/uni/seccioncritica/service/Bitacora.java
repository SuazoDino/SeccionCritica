package pe.uni.seccioncritica.service;

import java.util.List;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import pe.uni.seccioncritica.model.RegistroBitacora;
import pe.uni.seccioncritica.repository.BitacoraRepository;

/**
 * Bitácora de la coordinación. Se llama dentro de la transacción del cambio: si el cambio se revierte, la línea
 * también. El usuario sale de la sesión autenticada, nunca de un parámetro.
 */
@Component
public class Bitacora {
    static final int LIMITE_DETALLE = 300;
    private final BitacoraRepository repositorio;

    public Bitacora(BitacoraRepository repositorio) { this.repositorio = repositorio; }

    void registrar(String objeto, String accion, String detalle) {
        var texto = detalle.length() > LIMITE_DETALLE ? detalle.substring(0, LIMITE_DETALLE - 1) + "…" : detalle;
        repositorio.registrar(usuario(), objeto, accion, texto);
    }

    public List<RegistroBitacora> recientes() { return repositorio.recientes(300); }

    private static String usuario() {
        var autenticacion = SecurityContextHolder.getContext().getAuthentication();
        if (autenticacion == null || autenticacion.getName() == null) return "sistema";
        var nombre = autenticacion.getName();
        return nombre.length() > 40 ? nombre.substring(0, 40) : nombre;
    }
}
