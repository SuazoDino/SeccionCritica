package pe.uni.seccioncritica.seguridad;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.access.AccessDeniedHandlerImpl;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.servlet.FlashMap;
import org.springframework.web.servlet.support.SessionFlashMapManager;

/**
 * Formulario enviado con un token CSRF que ya no vale: la página estaba abierta desde antes de iniciar sesión
 * en otra pestaña o de que la sesión se renovara. No es un acceso prohibido, así que en vez de la página
 * "No tienes acceso" se vuelve a la página de origen (ya con un token nuevo) con un mensaje claro.
 * Cualquier otro acceso denegado sigue mostrando la página de error 403.
 */
class PaginaDesactualizada implements AccessDeniedHandler {
    static final String MENSAJE =
            "La página estaba desactualizada y no se guardó nada. Ya la recargamos: vuelve a intentarlo.";
    private final AccessDeniedHandler porDefecto = new AccessDeniedHandlerImpl();
    private static final SessionFlashMapManager MENSAJES = new SessionFlashMapManager();

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException excepcion)
            throws IOException, ServletException {
        if (!(excepcion instanceof CsrfException)) {
            porDefecto.handle(request, response, excepcion);
            return;
        }
        volver(request, response);
    }

    /** Redirige a la página de origen con el mensaje de página desactualizada. */
    static void volver(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var flash = new FlashMap();
        flash.put("error", MENSAJE);
        MENSAJES.saveOutputFlashMap(flash, request, response);
        response.sendRedirect(request.getContextPath() + origen(request));
    }

    /** Ruta de la página que envió el formulario, solo si es de este mismo sitio; si no, la portada del rol. */
    static String origen(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer == null) return "/";
        try {
            var uri = URI.create(referer);
            String ruta = uri.getRawPath();
            if (!request.getServerName().equalsIgnoreCase(uri.getHost()) || ruta == null) return "/";
            ruta = ruta.substring(Math.min(request.getContextPath().length(), ruta.length()));
            // Solo rutas simples del portal: nada de "//otro-sitio" ni caracteres raros.
            if (!ruta.matches("/[A-Za-z0-9/._-]*") || ruta.startsWith("//") || ruta.equals("/login")) return "/";
            return ruta;
        } catch (IllegalArgumentException e) {
            return "/";
        }
    }
}
