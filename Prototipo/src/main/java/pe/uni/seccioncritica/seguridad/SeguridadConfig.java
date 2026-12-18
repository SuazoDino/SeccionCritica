package pe.uni.seccioncritica.seguridad;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.ExceptionMappingAuthenticationFailureHandler;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
public class SeguridadConfig {
    /** Content-Security-Policy de todas las páginas: recursos propios y la tipografía de Google Fonts. */
    static final String POLITICA_CONTENIDO = "default-src 'self'; script-src 'self'; "
            + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; font-src 'self' https://fonts.gstatic.com; "
            + "img-src 'self' data:; connect-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; "
            + "frame-ancestors 'none'";

    @Bean
    SecurityFilterChain cadenaSeguridad(HttpSecurity http,
                                        @Value("${seccioncritica.recordarme-clave}") String claveRecordarme)
            throws Exception {
        http.authorizeHttpRequests(a -> a
                        .requestMatchers("/login", "/recuperar", "/activar", "/restablecer", "/error",
                                "/*.css", "/*.js", "/img/**", "/vendor/**", "/actuator/health/**").permitAll()
                        .requestMatchers("/admin/**", "/actuator/**").hasRole("ADMIN")
                        .requestMatchers("/").authenticated()
                        .anyRequest().hasRole("ESTUDIANTE"))
                .formLogin(f -> f
                        .loginPage("/login")
                        .usernameParameter("codigo")
                        .passwordParameter("clave")
                        .successHandler(manejadorExito())
                        .failureHandler(manejadorFallos()))
                .rememberMe(r -> r
                        .key(claveRecordarme.isBlank() ? UUID.randomUUID().toString() : claveRecordarme)
                        .rememberMeParameter("recordarme")
                        .tokenValiditySeconds(7 * 24 * 60 * 60))
                .sessionManagement(s -> s.invalidSessionStrategy(new SesionVencida()))
                // Token CSRF viejo (pestaña abierta antes de iniciar sesión): volver a la página, no "sin acceso".
                .exceptionHandling(e -> e.accessDeniedHandler(new PaginaDesactualizada()))
                .logout(l -> l.logoutSuccessUrl("/login?salida").deleteCookies("JSESSIONID"))
                .headers(h -> h
                        // El enlace de recuperación lleva el token en la URL: no debe filtrarse a otros sitios.
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.SAME_ORIGIN))
                        // Solo scripts propios (sin inline ni eval): un texto inyectado no puede ejecutar código.
                        // Los estilos inline los usan las barras de progreso y SweetAlert2.
                        .contentSecurityPolicy(c -> c.policyDirectives(POLITICA_CONTENIDO))
                        .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=(), payment=(), usb=()"))
                        .crossOriginOpenerPolicy(c -> c.policy(
                                org.springframework.security.web.header.writers.CrossOriginOpenerPolicyHeaderWriter.CrossOriginOpenerPolicy.SAME_ORIGIN)));
        return http.build();
    }

    /** Vuelve a la página que se pidió antes del login; si no hubo, a la portada de su rol. */
    private static SavedRequestAwareAuthenticationSuccessHandler manejadorExito() {
        return new SavedRequestAwareAuthenticationSuccessHandler() {
            @Override
            protected String determineTargetUrl(HttpServletRequest request, HttpServletResponse response,
                                                Authentication autenticacion) {
                return esAdministrador(autenticacion) ? "/admin" : "/inicio";
            }
        };
    }

    public static boolean esAdministrador(Authentication autenticacion) {
        return autenticacion != null && autenticacion.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }

    /** Cuenta sin activar y cuenta bloqueada reciben su propio mensaje; lo demás, el genérico. */
    private static ExceptionMappingAuthenticationFailureHandler manejadorFallos() {
        var manejador = new ExceptionMappingAuthenticationFailureHandler();
        manejador.setDefaultFailureUrl("/login?error");
        manejador.setExceptionMappings(Map.of(
                DisabledException.class.getName(), "/login?pendiente",
                LockedException.class.getName(), "/login?bloqueada"));
        return manejador;
    }

    @Bean
    PasswordEncoder codificadorClaves() { return new BCryptPasswordEncoder(); }
}
