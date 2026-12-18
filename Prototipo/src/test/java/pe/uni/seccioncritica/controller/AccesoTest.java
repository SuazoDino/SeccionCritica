package pe.uni.seccioncritica.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.logout;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Inicio de sesión, activación, bloqueo, cambio y recuperación de contraseña de punta a punta. */
@SpringBootTest
@AutoConfigureMockMvc
class AccesoTest {
    // Hash BCrypt de "Matricula2026", el mismo de data.sql.
    static final String CLAVE_DEMO = "$2a$10$14j6fa5SqAJ0aXOGDQDKzO.Q/w7Wd7xHgiSMvudW3QKyLQggKh5Hy";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;

    @BeforeEach
    void reiniciar() {
        db.update("DELETE FROM recuperacion");
        db.update("UPDATE cuenta SET clave_hash = ?, intentos_fallidos = 0, bloqueada_hasta = NULL", CLAVE_DEMO);
        db.update("UPDATE cuenta SET clave_hash = NULL WHERE estudiante_id = 6");
    }

    @Test
    void sinSesionTodoLlevaAlLogin() throws Exception {
        for (var ruta : new String[]{"/", "/oferta", "/matriculas"})
            mvc.perform(get(ruta)).andExpect(status().isFound()).andExpect(redirectedUrl("/login"));
        mvc.perform(post("/matricular").with(csrf()).param("seccion", "4"))
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void laPantallaDeLoginSeRenderiza() throws Exception {
        mvc.perform(get("/login"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Iniciar sesión")))
                .andExpect(content().string(containsString("¿Olvidaste tu contraseña?")))
                .andExpect(content().string(containsString("Código de estudiante o usuario")))
                .andExpect(content().string(not(containsString("Matricula2026"))))
                .andExpect(content().string(containsString("name=\"_csrf\"")));
        // Con sesión iniciada, /login lleva a la portada del rol.
        mvc.perform(get("/login").with(PaginasTest.sesion(1))).andExpect(redirectedUrl("/"));
    }

    @Test
    void loginCorrectoEntraALaOferta() throws Exception {
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave")
                        .user("20230001A").password("Matricula2026"))
                .andExpect(authenticated().withUsername("20230001A"))
                .andExpect(redirectedUrl("/inicio"));
        // El código no distingue mayúsculas.
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave")
                        .user("20230002b").password("Matricula2026"))
                .andExpect(authenticated());
    }

    @Test
    void loginIncorrectoNoRevelaQueFallo() throws Exception {
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave")
                        .user("20230001A").password("otra-clave"))
                .andExpect(unauthenticated()).andExpect(redirectedUrl("/login?error"));
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave")
                        .user("NOEXISTE").password("Matricula2026"))
                .andExpect(unauthenticated()).andExpect(redirectedUrl("/login?error"));
        mvc.perform(get("/login").param("error", ""))
                .andExpect(content().string(containsString("Código o contraseña incorrectos.")));
    }

    @Test
    void cerrarSesionVuelveAlLogin() throws Exception {
        mvc.perform(logout()).andExpect(redirectedUrl("/login?salida")).andExpect(unauthenticated());
    }

    @Test
    void sinTokenCsrfNoSeProcesa() throws Exception {
        // Sin token (típicamente porque la sesión venció con el formulario abierto) no se procesa nada:
        // se envía al login con el aviso de sesión expirada en lugar de una página 403.
        mvc.perform(post("/login").param("codigo", "20230001A").param("clave", "Matricula2026"))
                .andExpect(unauthenticated()).andExpect(redirectedUrl("/login?expirada"));
        mvc.perform(post("/recuperar").param("codigo", "20230001A")).andExpect(redirectedUrl("/login?expirada"));
        org.junit.jupiter.api.Assertions.assertEquals(0,
                db.queryForObject("SELECT COUNT(*) FROM recuperacion", Integer.class));
        mvc.perform(get("/login").param("expirada", ""))
                .andExpect(content().string(containsString("Tu sesión expiró")));
    }

    @Test
    void recuperacionCompleta() throws Exception {
        var enlace = solicitarEnlace("20230002B");
        var token = enlace.substring(enlace.indexOf("token=") + 6);

        mvc.perform(get("/restablecer").param("token", token))
                .andExpect(status().isOk()).andExpect(content().string(containsString("Crea una contraseña nueva")));

        mvc.perform(post("/restablecer").with(csrf()).param("token", token)
                        .param("clave", "NuevaClave1").param("confirmacion", "OtraClave1"))
                .andExpect(content().string(containsString("Las contraseñas no coinciden.")));
        mvc.perform(post("/restablecer").with(csrf()).param("token", token)
                        .param("clave", "corta1").param("confirmacion", "corta1"))
                .andExpect(content().string(containsString("al menos 8 caracteres")));
        mvc.perform(post("/restablecer").with(csrf()).param("token", token)
                        .param("clave", "solamenteletras").param("confirmacion", "solamenteletras"))
                .andExpect(content().string(containsString("letras y números")));

        mvc.perform(post("/restablecer").with(csrf()).param("token", token)
                        .param("clave", "NuevaClave1").param("confirmacion", "NuevaClave1"))
                .andExpect(redirectedUrl("/login?restablecida"));

        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave")
                        .user("20230002B").password("NuevaClave1"))
                .andExpect(authenticated());
        mvc.perform(formLogin("/login").userParameter("codigo").passwordParam("clave")
                        .user("20230002B").password("Matricula2026"))
                .andExpect(unauthenticated());

        // El enlace es de un solo uso.
        mvc.perform(post("/restablecer").with(csrf()).param("token", token)
                        .param("clave", "OtraClave2").param("confirmacion", "OtraClave2"))
                .andExpect(content().string(containsString("El enlace ya no es válido")));
    }

    @Test
    void codigoInexistenteRecibeLaMismaRespuesta() throws Exception {
        mvc.perform(post("/recuperar").with(csrf()).param("codigo", "20991234Z"))
                .andExpect(redirectedUrl("/recuperar"))
                .andExpect(flash().attribute("enviado", true))
                .andExpect(flash().attributeCount(1));
    }

    @Test
    void unEnlaceNuevoAnulaElAnterior() throws Exception {
        var primero = solicitarEnlace("20230001A");
        var segundo = solicitarEnlace("20230001A");
        mvc.perform(get(primero.substring(primero.indexOf("/restablecer"))))
                .andExpect(content().string(containsString("El enlace ya no es válido")));
        mvc.perform(get(segundo.substring(segundo.indexOf("/restablecer"))))
                .andExpect(content().string(containsString("Crea una contraseña nueva")));
    }

    @Test
    void enlaceVencidoOInventadoNoSirve() throws Exception {
        var enlace = solicitarEnlace("20230003C");
        db.update("UPDATE recuperacion SET expira = expira - INTERVAL '31' MINUTE");
        mvc.perform(get(enlace.substring(enlace.indexOf("/restablecer"))))
                .andExpect(content().string(containsString("El enlace ya no es válido")))
                .andExpect(content().string(not(containsString("Guardar contraseña"))));
        mvc.perform(get("/restablecer").param("token", "inventado"))
                .andExpect(content().string(containsString("El enlace ya no es válido")));
        mvc.perform(get("/restablecer")).andExpect(status().isOk())
                .andExpect(content().string(containsString("El enlace ya no es válido")));
    }

    /** Cookie de una sesión que ya no existe, como tras reiniciar el servidor. */
    private static org.springframework.test.web.servlet.request.RequestPostProcessor cookieVieja() {
        return r -> {
            r.setRequestedSessionId("sesion-que-ya-no-existe");
            r.setRequestedSessionIdValid(false);
            return r;
        };
    }

    @Test
    void conUnaCookieViejaLasPaginasPublicasCarganSinAviso() throws Exception {
        mvc.perform(get("/login").with(cookieVieja())).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/restablecer?token=abc").with(cookieVieja()))
                .andExpect(redirectedUrl("/restablecer?token=abc"));
        mvc.perform(get("/activar").with(cookieVieja())).andExpect(redirectedUrl("/activar"));
    }

    @Test
    void conUnaCookieViejaElPortalAvisaQueLaSesionExpiro() throws Exception {
        mvc.perform(get("/oferta").with(cookieVieja())).andExpect(redirectedUrl("/login?expirada"));
        // El formulario quedó abierto y la sesión venció: su token CSRF vivía en la sesión vieja.
        mvc.perform(post("/login").with(cookieVieja())
                        .param("codigo", "20230001A").param("clave", "Matricula2026").param("_csrf", "token-de-la-sesion-vieja"))
                .andExpect(unauthenticated()).andExpect(redirectedUrl("/login?expirada"));
    }

    /** Formulario enviado desde una página que se abrió antes de iniciar sesión en otra pestaña. */
    private org.springframework.mock.web.MockHttpSession enviarDesde(String referer,
            org.springframework.test.web.servlet.request.RequestPostProcessor token, String destino) throws Exception {
        var resultado = mvc.perform(post("/matricular").with(PaginasTest.sesion(1)).with(token)
                        .header("Referer", referer).param("seccion", "4"))
                .andExpect(redirectedUrl(destino)).andReturn();
        return (org.springframework.mock.web.MockHttpSession) resultado.getRequest().getSession();
    }

    @Test
    void unFormularioViejoVuelveALaPaginaConUnAvisoEnVezDeNegarElAcceso() throws Exception {
        var invalido = csrf().useInvalidToken();
        var matriculas = "SELECT COUNT(*) FROM matricula";
        int antes = db.queryForObject(matriculas, Integer.class);
        var sesion = enviarDesde("http://localhost/oferta", invalido, "/oferta");
        mvc.perform(get("/oferta").session(sesion).with(PaginasTest.sesion(1)))
                .andExpect(content().string(containsString("La página estaba desactualizada y no se guardó nada")));
        assertEquals(antes, db.queryForObject(matriculas, Integer.class), "no se guardó nada");

        // Solo se vuelve a páginas de este sitio; lo demás, a la portada del rol.
        enviarDesde("https://otro.example/oferta", invalido, "/");
        enviarDesde("http://localhost//otro.example/oferta", invalido, "/");
        enviarDesde("http://localhost/login", invalido, "/");
        enviarDesde("http://localhost/%zz", invalido, "/");
        enviarDesde("http://localhost/oferta?x=<script>", invalido, "/");
        enviarDesde("http://localhost/admin/secciones/101", invalido, "/admin/secciones/101");
        enviarDesde("http://localhost/admin/secciones/abc", invalido, "/");
        enviarDesde("http://localhost/otra-pagina", invalido, "/");
        mvc.perform(post("/matricular").with(PaginasTest.sesion(1)).with(invalido).param("seccion", "4"))
                .andExpect(redirectedUrl("/"));

        // Sin token en la sesión pero con la sesión viva: tampoco venció nada.
        enviarDesde("http://localhost/matriculas", r -> {
            r.setRequestedSessionId("sesion-viva");
            r.setRequestedSessionIdValid(true);
            return r;
        }, "/matriculas");

        // Un acceso realmente prohibido sigue siendo la página 403.
        mvc.perform(get("/admin").with(PaginasTest.sesion(1))).andExpect(status().isForbidden());
    }

    @Test
    void cuentaSinActivarSeActivaConElEnlace() throws Exception {
        // Ni siquiera la contraseña de demostración sirve: la cuenta no tiene contraseña todavía.
        mvc.perform(login("20230006F", "Matricula2026"))
                .andExpect(unauthenticated()).andExpect(redirectedUrl("/login?pendiente"));
        mvc.perform(get("/login").param("pendiente", ""))
                .andExpect(content().string(containsString("Tu cuenta aún no está activada")));
        mvc.perform(get("/activar")).andExpect(status().isOk())
                .andExpect(content().string(containsString("Activa tu cuenta")));

        var enlace = solicitarEnlace("/activar", "20230006f");
        mvc.perform(post("/restablecer").with(csrf()).param("token", token(enlace))
                        .param("clave", "PrimeraClave7").param("confirmacion", "PrimeraClave7"))
                .andExpect(redirectedUrl("/login?restablecida"));
        mvc.perform(login("20230006F", "PrimeraClave7")).andExpect(authenticated());
    }

    @Test
    void cincoFallosBloqueanLaCuentaAunConLaClaveCorrecta() throws Exception {
        for (int i = 0; i < 4; i++)
            mvc.perform(login("20230003C", "equivocada1")).andExpect(redirectedUrl("/login?error"));
        // Un acierto antes del quinto fallo reinicia el contador.
        mvc.perform(login("20230003C", "Matricula2026")).andExpect(authenticated());
        for (int i = 0; i < 4; i++)
            mvc.perform(login("20230003C", "equivocada1")).andExpect(redirectedUrl("/login?error"));
        mvc.perform(login("20230003c", "equivocada1")).andExpect(redirectedUrl("/login?error"));

        mvc.perform(login("20230003C", "Matricula2026"))
                .andExpect(unauthenticated()).andExpect(redirectedUrl("/login?bloqueada"));
        mvc.perform(get("/login").param("bloqueada", ""))
                .andExpect(content().string(containsString("Demasiados intentos fallidos")));
        // Las otras cuentas no se ven afectadas.
        mvc.perform(login("20230001A", "Matricula2026")).andExpect(authenticated());

        // Pasado el bloqueo vuelve a entrar.
        db.update("UPDATE cuenta SET bloqueada_hasta = CURRENT_TIMESTAMP - INTERVAL '1' MINUTE WHERE estudiante_id = 3");
        mvc.perform(login("20230003C", "Matricula2026")).andExpect(authenticated());
    }

    @Test
    void recuperarLaContrasenaLevantaElBloqueo() throws Exception {
        for (int i = 0; i < 5; i++) mvc.perform(login("20230002B", "equivocada1"));
        mvc.perform(login("20230002B", "Matricula2026")).andExpect(redirectedUrl("/login?bloqueada"));
        var enlace = solicitarEnlace("/recuperar", "20230002B");
        mvc.perform(post("/restablecer").with(csrf()).param("token", token(enlace))
                .param("clave", "Desbloqueo9").param("confirmacion", "Desbloqueo9"));
        mvc.perform(login("20230002B", "Desbloqueo9")).andExpect(authenticated());
    }

    @Test
    void miCuentaMuestraLosDatosYCambiaLaContrasena() throws Exception {
        mvc.perform(get("/cuenta")).andExpect(redirectedUrl("/login"));
        var ana = PaginasTest.sesion(1);
        mvc.perform(get("/cuenta").with(ana)).andExpect(status().isOk())
                .andExpect(content().string(containsString("Ana Torres")))
                .andExpect(content().string(containsString("a***@uni.pe")))
                .andExpect(content().string(not(containsString("ana.torres@uni.pe"))));

        cambiar(ana, "otra-clave1", "NuevaClave1", "NuevaClave1", "La contraseña actual no es correcta.");
        cambiar(ana, "Matricula2026", "NuevaClave1", "Distinta1", "Las contraseñas no coinciden.");
        cambiar(ana, "Matricula2026", "Matricula2026", "Matricula2026", "debe ser distinta de la actual");
        cambiar(ana, "Matricula2026", "NuevaClave1", "NuevaClave1", "Tu contraseña se actualizó.");

        mvc.perform(login("20230001A", "Matricula2026")).andExpect(unauthenticated());
        mvc.perform(login("20230001A", "NuevaClave1")).andExpect(authenticated());
        mvc.perform(post("/cuenta/clave").with(ana).param("actual", "NuevaClave1")).andExpect(redirectedUrl("/login?expirada"));
    }

    private void cambiar(org.springframework.test.web.servlet.request.RequestPostProcessor sesion,
                         String actual, String clave, String confirmacion, String mensaje) throws Exception {
        var flash = mvc.perform(post("/cuenta/clave").with(sesion).with(csrf()).param("actual", actual)
                        .param("clave", clave).param("confirmacion", confirmacion))
                .andExpect(redirectedUrl("/cuenta")).andReturn().getFlashMap();
        var texto = String.valueOf(flash.getOrDefault("exito", flash.get("error")));
        org.junit.jupiter.api.Assertions.assertTrue(texto.contains(mensaje), texto);
    }

    private static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.FormLoginRequestBuilder
            login(String codigo, String clave) {
        return formLogin("/login").userParameter("codigo").passwordParam("clave").user(codigo).password(clave);
    }

    private static String token(String enlace) { return enlace.substring(enlace.indexOf("token=") + 6); }

    private String solicitarEnlace(String codigo) throws Exception { return solicitarEnlace("/recuperar", codigo); }

    private String solicitarEnlace(String ruta, String codigo) throws Exception {
        var flash = mvc.perform(post(ruta).with(csrf()).param("codigo", codigo))
                .andExpect(redirectedUrl(ruta))
                .andExpect(flash().attribute("enviado", true))
                .andReturn().getFlashMap();
        return (String) flash.get("enlaceDemo");
    }

    @Test
    void activarSoloAceptaCodigosDeOchoDigitosYUnaLetra() throws Exception {
        for (var malo : new String[]{"admin", "2023000A", "202300011A", "20230001", "20230001AB", "2023-0001A",
                "20230001 A", "A20230001", "20230001Ñ", "' OR 1=1 --"}) {
            mvc.perform(post("/activar").with(csrf()).param("codigo", malo))
                    .andExpect(redirectedUrl("/activar"))
                    .andExpect(flash().attribute("error", containsString("8 dígitos y una letra")))
                    .andExpect(flash().attributeCount(1));
        }
        // La letra en minúscula y los espacios al borde se aceptan: es la misma cuenta.
        org.junit.jupiter.api.Assertions.assertNotNull(solicitarEnlace("/activar", "  20230001a "));
    }

    @Test
    void todasLasPaginasEnvianCabecerasDeSeguridad() throws Exception {
        for (var ruta : new String[]{"/login", "/activar"}) {
            mvc.perform(get(ruta))
                    .andExpect(header().string("Content-Security-Policy", containsString("script-src 'self';")))
                    .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                    .andExpect(header().string("Content-Security-Policy", not(containsString("unsafe-eval"))))
                    .andExpect(header().string("Permissions-Policy", containsString("camera=()")))
                    .andExpect(header().string("Cross-Origin-Opener-Policy", "same-origin"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("Referrer-Policy", "same-origin"));
        }
    }
}
