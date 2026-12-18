package pe.uni.seccioncritica.seguridad;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

/** Sin ADMIN_CLAVE válida la aplicación no arranca: así no queda desplegada sin administrador. */
class AdministradorInicialTest {
    @Test
    void claveCortaDetieneElArranque() {
        assertThrows(IllegalStateException.class, () -> new AdministradorInicial(null, null, "coordinacion", "corta").crearSiFalta());
    }

    @Test
    void sinVariablesNoHaceNada() {
        assertDoesNotThrow(() -> new AdministradorInicial(null, null, "", "").crearSiFalta());
    }
}
