package pe.uni.seccioncritica.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import pe.uni.seccioncritica.exception.ClaveInvalidaException;
import pe.uni.seccioncritica.model.Cuenta;
import pe.uni.seccioncritica.repository.CuentaRepository;

/**
 * Pruebas unitarias de CuentaService aisladas con dobles de prueba (Mockito), sin base de datos ni Spring.
 * Repositorio y codificador son stubs (respuestas fijas); el notificador es un mock (se verifica la interacción).
 * Cada prueba sigue el patrón Arrange / Act / Assert.
 */
class CuentaServiceTest {
    static final Cuenta ANA = new Cuenta(1, "20230001A", "Ana Torres", "ana.torres@uni.pe", "hash-actual", false);
    static final Cuenta PENDIENTE = new Cuenta(6, "20230006F", "Carla Ríos", "carla.rios@uni.pe", null, false);

    CuentaRepository cuentas;
    PasswordEncoder codificador;
    Notificador notificador;
    CuentaService servicio;

    @BeforeEach
    void preparar() {
        cuentas = mock(CuentaRepository.class);
        codificador = mock(PasswordEncoder.class);
        notificador = mock(Notificador.class);
        servicio = new CuentaService(cuentas, codificador, notificador, "https://portal.uni.pe");
        when(cuentas.buscar(1)).thenReturn(Optional.of(ANA));
        when(codificador.matches("Actual123", "hash-actual")).thenReturn(true);
        when(codificador.encode(anyString())).thenAnswer(i -> "hash-" + i.getArgument(0));
    }

    @Test
    void cambiarLaClaveGuardaElHashYAvisaUnaSolaVez() {
        // Act
        servicio.cambiarClave(1, "Actual123", "NuevaClave9", "NuevaClave9");
        // Assert: estado guardado y comportamiento (aviso exacto, una vez, a la cuenta correcta)
        verify(cuentas).cambiarClave(1, "hash-NuevaClave9");
        verify(cuentas).anularRecuperaciones(1);
        verify(notificador, times(1)).avisarCambioDeClave(ANA);
        verifyNoMoreInteractions(notificador);
    }

    @Test
    void conLaClaveActualIncorrectaNoSeTocaNadaNiSeAvisa() {
        var error = assertThrows(ClaveInvalidaException.class,
                () -> servicio.cambiarClave(1, "otra-clave1", "NuevaClave9", "NuevaClave9"));
        assertEquals("La contraseña actual no es correcta.", error.getMessage());
        verify(cuentas, never()).cambiarClave(anyLong(), anyString());
        verifyNoInteractions(notificador);
    }

    @Test
    void cadaRequisitoDeLaClaveNuevaTieneSuMensaje() {
        assertMensaje("corta1", "corta1", "al menos 8 caracteres");
        assertMensaje("a".repeat(70) + "1ñ", "a".repeat(70) + "1ñ", "demasiado larga");
        assertMensaje("soloLetras", "soloLetras", "letras y números");
        assertMensaje("12345678", "12345678", "letras y números");
        assertMensaje("NuevaClave9", "NuevaClave8", "no coinciden");
        assertMensaje("Actual123", "Actual123", "distinta de la actual");
        verify(cuentas, never()).cambiarClave(anyLong(), anyString());
    }

    @Test
    void elLimiteDe72BytesSeCuentaEnUtf8() {
        // 71 letras + 1 dígito = 72 bytes: se acepta. Con una "ñ" (2 bytes) ya son 73: se rechaza.
        servicio.cambiarClave(1, "Actual123", "a".repeat(71) + "1", "a".repeat(71) + "1");
        verify(notificador).avisarCambioDeClave(ANA);
        assertMensaje("ñ" + "a".repeat(70) + "1", "ñ" + "a".repeat(70) + "1", "demasiado larga");
    }

    @Test
    void unaCuentaSinActivarNoPuedeCambiarLaClaveConSesion() {
        when(cuentas.buscar(6)).thenReturn(Optional.of(PENDIENTE));
        assertThrows(ClaveInvalidaException.class, () -> servicio.cambiarClave(6, "loquesea1", "NuevaClave9", "NuevaClave9"));
        verifyNoInteractions(codificador, notificador);
    }

    @Test
    void laRecuperacionEnviaUnEnlaceConElDominioConfigurado() {
        when(cuentas.buscarPorCodigo("20230001A")).thenReturn(Optional.of(ANA));
        var enlace = servicio.solicitarRecuperacion("  20230001A ").orElseThrow();
        assertTrue(enlace.startsWith("https://portal.uni.pe/restablecer?token="));
        // Cada enlace es distinto e impredecible (token aleatorio de 32 bytes en Base64 URL).
        var otro = servicio.solicitarRecuperacion("20230001A").orElseThrow();
        verify(cuentas, times(2)).anularRecuperaciones(1);
        verify(cuentas, times(2)).registrarRecuperacion(argThat(h -> h.length() == 64), eq(1L), any());
        verify(notificador).enviarRecuperacion(ANA, enlace);
        verify(notificador).enviarRecuperacion(ANA, otro);
        assertNotEquals(enlace, otro);
        assertTrue(enlace.substring(enlace.indexOf("token=") + 6).matches("[A-Za-z0-9_-]{43}"));
        // Un código desconocido no envía nada.
        assertTrue(servicio.solicitarRecuperacion("NOEXISTE").isEmpty());
        verifyNoMoreInteractions(notificador);
    }

    @Test
    void restablecerConsumeElEnlaceGuardaLaClaveYAvisa() {
        when(cuentas.consumirRecuperacion(anyString(), any())).thenReturn(Optional.of(1L));
        servicio.restablecer("token-valido", "NuevaClave9", "NuevaClave9");
        verify(cuentas).cambiarClave(1, "hash-NuevaClave9");
        verify(cuentas).anularRecuperaciones(1);
        verify(notificador).avisarCambioDeClave(ANA);

        // Una cuenta sin activar se activa con el enlace: no hay "cambio" que avisar.
        when(cuentas.buscar(6)).thenReturn(Optional.of(PENDIENTE));
        when(cuentas.consumirRecuperacion(anyString(), any())).thenReturn(Optional.of(6L));
        servicio.restablecer("token-activacion", "Primera123", "Primera123");
        verify(cuentas).cambiarClave(6, "hash-Primera123");
        verify(notificador, never()).avisarCambioDeClave(PENDIENTE);
    }

    @Test
    void unEnlaceInvalidoNoCambiaNada() {
        when(cuentas.consumirRecuperacion(anyString(), any())).thenReturn(Optional.empty());
        assertThrows(pe.uni.seccioncritica.exception.EnlaceInvalidoException.class,
                () -> servicio.restablecer("vencido", "NuevaClave9", "NuevaClave9"));
        assertThrows(pe.uni.seccioncritica.exception.EnlaceInvalidoException.class,
                () -> servicio.restablecer(" ", "NuevaClave9", "NuevaClave9"));
        assertThrows(ClaveInvalidaException.class, () -> servicio.restablecer("x", "corta", "corta"),
                "la clave se valida antes de consumir el enlace");
        assertFalse(servicio.enlaceVigente(null));
        assertFalse(servicio.enlaceVigente(""));
        assertFalse(servicio.enlaceVigente("   "));
        when(cuentas.recuperacionVigente(anyString(), any())).thenReturn(true);
        assertTrue(servicio.enlaceVigente("token-valido"));
        verify(cuentas, never()).cambiarClave(anyLong(), anyString());
        verifyNoInteractions(notificador);
    }

    private void assertMensaje(String clave, String confirmacion, String esperado) {
        var error = assertThrows(ClaveInvalidaException.class,
                () -> servicio.cambiarClave(1, "Actual123", clave, confirmacion));
        assertTrue(error.getMessage().contains(esperado), error.getMessage());
    }

    @Test
    void elEnlaceDeActivacionDuraMasQueElDeRecuperacion() {
        when(cuentas.buscarPorCodigo("20230006F")).thenReturn(Optional.of(PENDIENTE));
        when(cuentas.buscarPorCodigo("20230001A")).thenReturn(Optional.of(ANA));
        var antes = java.time.OffsetDateTime.now();

        servicio.solicitarRecuperacion("20230006F");
        servicio.solicitarRecuperacion("20230001A");

        var vencimientos = org.mockito.ArgumentCaptor.forClass(java.time.OffsetDateTime.class);
        verify(cuentas, times(2)).registrarRecuperacion(anyString(), anyLong(), vencimientos.capture());
        var activacion = vencimientos.getAllValues().get(0);
        var recuperacion = vencimientos.getAllValues().get(1);
        assertTrue(activacion.isAfter(antes.plusHours(71)), "la activación vence en 72 horas");
        assertTrue(recuperacion.isBefore(antes.plusMinutes(31)), "la recuperación vence en 30 minutos");
        verify(notificador).enviarRecuperacion(eq(PENDIENTE), startsWith("https://portal.uni.pe/restablecer?token="));
    }
}
