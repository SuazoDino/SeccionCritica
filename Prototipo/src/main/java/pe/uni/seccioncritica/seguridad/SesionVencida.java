package pe.uni.seccioncritica.seguridad;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.security.web.session.InvalidSessionStrategy;

/**
 * Qué hacer cuando el navegador trae una cookie de sesión que ya no existe (venció o el servidor se reinició).
 * <ul>
 *   <li>Si solo estaba abriendo una página pública (login, activar, recuperar), se le muestra tal cual,
 *       sin avisos: no perdió nada.</li>
 *   <li>Si estaba usando el portal o enviando un formulario, vuelve al login con el aviso de sesión expirada.</li>
 * </ul>
 */
class SesionVencida implements InvalidSessionStrategy {
    private static final Set<String> PUBLICAS = Set.of("/login", "/recuperar", "/activar", "/restablecer");

    @Override
    public void onInvalidSessionDetected(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.getSession(true);   // sesión nueva: la siguiente solicitud ya no se considera vencida
        String ruta = request.getRequestURI().substring(request.getContextPath().length());
        boolean paginaPublica = "GET".equals(request.getMethod()) && PUBLICAS.contains(ruta);
        String destino = paginaPublica
                ? request.getRequestURI() + (request.getQueryString() == null ? "" : "?" + request.getQueryString())
                : request.getContextPath() + "/login?expirada";
        response.sendRedirect(destino);
    }
}
