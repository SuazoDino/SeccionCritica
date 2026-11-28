package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;

/**
 * Una regla académica de matrícula. Cada regla es una clase (Replace Conditional with Polymorphism): agregar o
 * cambiar una regla no toca a las demás ni a quien las usa. La matrícula, la lista de espera y la oferta
 * evalúan la misma lista ({@link ReglasMatricula}), así que la pantalla nunca promete algo que el servidor
 * rechace.
 */
public interface ReglaMatricula {
    /** @return el impedimento si la regla no se cumple; vacío si la solicitud la cumple */
    Optional<Impedimento> evaluar(Solicitud solicitud);
}
