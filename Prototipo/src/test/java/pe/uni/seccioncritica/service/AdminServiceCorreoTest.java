package pe.uni.seccioncritica.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;
import pe.uni.seccioncritica.exception.DatosInvalidosException;

/** Correo de los alumnos: formato y, si se configura, el dominio institucional. */
class AdminServiceCorreoTest {
    @Test
    void conDominioSoloAceptaElInstitucional() {
        assertEquals("dino.suazo.z@uni.pe", AdminService.correo("  Dino.Suazo.Z@UNI.pe ", "uni.pe"));
        var e = assertThrows(DatosInvalidosException.class, () -> AdminService.correo("dino@gmail.com", "uni.pe"));
        assertEquals("El correo debe ser @uni.pe.", e.getMessage());
        // Un dominio que solo termina parecido no pasa.
        assertThrows(DatosInvalidosException.class, () -> AdminService.correo("dino@falsouni.pe", "uni.pe"));
    }

    @Test
    void variosDominiosSeparadosPorComas() {
        assertEquals("amigo@gmail.com", AdminService.correo("Amigo@Gmail.com", "uni.pe, gmail.com"));
        assertEquals("dino.suazo.z@uni.pe", AdminService.correo("dino.suazo.z@uni.pe", "uni.pe,gmail.com"));
        var e = assertThrows(DatosInvalidosException.class, () -> AdminService.correo("x@hotmail.com", "uni.pe,gmail.com"));
        assertEquals("El correo debe ser @uni.pe o @gmail.com.", e.getMessage());
    }

    @Test
    void sinDominioAceptaCualquierCorreoValido() {
        assertEquals("dino@gmail.com", AdminService.correo("dino@gmail.com", ""));
        assertThrows(DatosInvalidosException.class, () -> AdminService.correo("sin-arroba", ""));
    }
}
