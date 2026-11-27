package pe.uni.seccioncritica.service;

import pe.uni.seccioncritica.model.Cuenta;

/** Canal por el que el estudiante recibe los avisos de su cuenta. */
public interface Notificador {
    /** Enlace para crear la contraseña: de recuperación si la cuenta está activa, de activación si no. */
    void enviarRecuperacion(Cuenta cuenta, String enlace);

    /** Aviso de seguridad: si el estudiante no hizo el cambio, sabe que debe reaccionar. */
    void avisarCambioDeClave(Cuenta cuenta);
}
