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

    /**
     * Página que envió el formulario, elegida de una lista fija de páginas del portal: el destino nunca se arma con
     * texto del Referer, así que no sirve para redirigir a otro sitio. Si no es una de ellas, la portada del rol.
     */
    static String origen(HttpServletRequest request) {
        String referer = request.getHeader("Referer");
        if (referer == null) return "/";
        try {
            var uri = URI.create(referer);
            String ruta = uri.getRawPath();
            if (ruta == null || !request.getServerName().equalsIgnoreCase(uri.getHost())) return "/";
            ruta = ruta.substring(Math.min(request.getContextPath().length(), ruta.length()));
            return switch (ruta) {
                case "/inicio" -> "/inicio";
                case "/oferta" -> "/oferta";
                case "/matriculas" -> "/matriculas";
                case "/avance" -> "/avance";
                case "/historial" -> "/historial";
                case "/cuenta" -> "/cuenta";
                case "/admin" -> "/admin";
                case "/admin/oferta" -> "/admin/oferta";
                case "/admin/alumnos" -> "/admin/alumnos";
                case "/admin/calendario" -> "/admin/calendario";
                case "/admin/bitacora" -> "/admin/bitacora";
                default -> ficha(ruta);
            };
        } catch (IllegalArgumentException e) {
            return "/";
        }
    }

    /** Ficha de una sección, alumno o curso: el prefijo es fijo y el identificador se vuelve a escribir como número. */
    private static String ficha(String ruta) {
        for (String prefijo : new String[] {"/admin/secciones/", "/admin/alumnos/", "/admin/cursos/"}) {
            if (ruta.startsWith(prefijo)) {
                String resto = ruta.substring(prefijo.length());
                if (resto.matches("\\d{1,12}")) return switch (prefijo) {
                    case "/admin/secciones/" -> "/admin/secciones/" + Long.parseLong(resto);
                    case "/admin/alumnos/" -> "/admin/alumnos/" + Long.parseLong(resto);
                    default -> "/admin/cursos/" + Long.parseLong(resto);
                };
            }
        }
        return "/";
    }
}
