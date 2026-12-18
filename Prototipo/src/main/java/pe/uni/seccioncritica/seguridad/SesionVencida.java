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
 *   <li>Si la sesión sigue viva (solo faltaba el token CSRF de un formulario viejo), vuelve a la página con un
 *       aviso para reintentar.</li>
 * </ul>
 */
class SesionVencida implements InvalidSessionStrategy {
    private static final Set<String> PUBLICAS = Set.of("/login", "/recuperar", "/activar", "/restablecer");

    @Override
    public void onInvalidSessionDetected(HttpServletRequest request, HttpServletResponse response) throws IOException {
        // Spring también llega aquí si falta el token CSRF; con la sesión viva no venció nada: la página era vieja
        // (p. ej. se inició sesión en otra pestaña después de abrirla).
        if (request.getRequestedSessionId() != null && request.isRequestedSessionIdValid()) {
            PaginaDesactualizada.volver(request, response);
            return;
        }
        request.getSession(true);   // sesión nueva: la siguiente solicitud ya no se considera vencida
        String ruta = request.getRequestURI().substring(request.getContextPath().length());
        boolean paginaPublica = "GET".equals(request.getMethod()) && PUBLICAS.contains(ruta);
        String consulta = request.getQueryString();
        // La consulta se conserva solo si puede viajar como URI sin caracteres de control ni fragmentos.
        String sufijo = consulta != null && consultaSegura(consulta)
                ? "?" + consulta : "";
        String destino = paginaPublica
                ? request.getContextPath() + ruta + sufijo
                : request.getContextPath() + "/login?expirada";
        response.sendRedirect(destino);
    }

    private static boolean consultaSegura(String consulta) {
        String permitidos = "%._~!$&'()*+,;=:@/?-";
        for (int i = 0; i < consulta.length(); i++) {
            char c = consulta.charAt(i);
            if (!(c >= 'a' && c <= 'z') && !(c >= 'A' && c <= 'Z')
                    && !(c >= '0' && c <= '9') && permitidos.indexOf(c) < 0) return false;
        }
        return true;
    }
}
