package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;
import pe.uni.seccioncritica.exception.CreditosExcedidosException;
import pe.uni.seccioncritica.model.EstadoSeccion;

/** Los créditos matriculados no pueden superar el máximo del estudiante. */
class LimiteDeCreditos implements ReglaMatricula {
    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        int libres = s.contexto().creditosLibres();
        if (s.curso().creditos() <= libres) return Optional.empty();
        return Optional.of(new Impedimento(EstadoSeccion.EXCEDE_CREDITOS,
                "Necesitas " + s.curso().creditos() + " créditos y te quedan " + Math.max(0, libres) + ".",
                new CreditosExcedidosException()));
    }
}
