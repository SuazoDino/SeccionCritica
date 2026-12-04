package pe.uni.seccioncritica.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

/**
 * Fachada de enrutamiento del patrón Strangler Fig. Quien verifica ({@link VerificacionAcademicaService}) solo
 * conoce la interfaz; esta fachada decide, por configuración, si cada estudiante va al verificador actual
 * (simulado) o al nuevo (HTTP). El reparto es estable: el mismo estudiante siempre va al mismo lado.
 * <ul>
 *   <li><b>T1, fase inicial</b> ({@code porcentaje=0}): el nuevo existe y está probado, pero no recibe tráfico.</li>
 *   <li><b>T2, transición</b> ({@code 1–99}): una parte de los estudiantes usa el nuevo; si falla, el circuit
 *       breaker protege la matrícula.</li>
 *   <li><b>T3, fase final</b> ({@code 100}): todo va al nuevo; el simulado queda para pruebas y demo.</li>
 * </ul>
 */
@Primary
@Component
final class VerificadorEnrutado implements VerificadorAcademico {
    private static final Logger log = LoggerFactory.getLogger(VerificadorEnrutado.class);

    private final VerificadorAcademico actual;
    private final VerificadorAcademico nuevo;
    private final int porcentaje;

    @Autowired
    VerificadorEnrutado(VerificadorAcademicoDemo actual, VerificadorAcademicoHttp nuevo,
                        @Value("${verificacion.http.porcentaje:0}") int porcentaje) {
        this((VerificadorAcademico) actual, nuevo, porcentaje);
        if (porcentaje > 0 && !nuevo.configurado())
            throw new IllegalStateException("verificacion.http.porcentaje=" + porcentaje
                    + " exige configurar verificacion.http.url (VERIFICACION_ACADEMICA_URL)");
    }

    VerificadorEnrutado(VerificadorAcademico actual, VerificadorAcademico nuevo, int porcentaje) {
        if (porcentaje < 0 || porcentaje > 100)
            throw new IllegalArgumentException("verificacion.http.porcentaje debe estar entre 0 y 100: " + porcentaje);
        this.actual = actual;
        this.nuevo = nuevo;
        this.porcentaje = porcentaje;
        log.info("evento=strangler_fig_verificacion fase={} porcentajeAlNuevo={}", fase(), porcentaje);
    }

    String fase() { return porcentaje == 0 ? "T1" : porcentaje == 100 ? "T3" : "T2"; }

    boolean vaAlNuevo(long estudianteId) { return Math.floorMod(estudianteId, 100) < porcentaje; }

    @Override
    public void verificar(long estudianteId) {
        (vaAlNuevo(estudianteId) ? nuevo : actual).verificar(estudianteId);
    }
}
