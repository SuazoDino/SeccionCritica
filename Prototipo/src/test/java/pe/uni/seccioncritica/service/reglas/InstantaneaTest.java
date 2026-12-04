package pe.uni.seccioncritica.service.reglas;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import pe.uni.seccioncritica.model.CursoOferta;
import pe.uni.seccioncritica.model.SeccionOferta;

import static org.junit.jupiter.api.Assertions.*;

class InstantaneaTest {
    @Test
    void laOfertaNoCambiaAlModificarLaListaOriginal() {
        List<SeccionOferta> original = new ArrayList<>();
        var oferta = new CursoOferta(null, original);
        original.add(null);
        assertTrue(oferta.secciones().isEmpty());
        assertThrows(UnsupportedOperationException.class, () -> oferta.secciones().clear());
    }

    @Test
    void elContextoConservaUnaInstantaneaDeLasReglas() {
        var aprobados = new HashSet<Long>();
        var inscripciones = new HashMap<Long, pe.uni.seccioncritica.model.Inscripcion>();
        var agenda = new ArrayList<pe.uni.seccioncritica.model.EventoAgenda>();
        aprobados.add(1L);
        var contexto = new ContextoEstudiante(null, aprobados, inscripciones, 0, agenda);
        aprobados.add(2L);
        assertEquals(java.util.Set.of(1L), contexto.aprobados());
        assertThrows(UnsupportedOperationException.class, () -> contexto.aprobados().clear());
        assertThrows(UnsupportedOperationException.class, () -> contexto.inscripcionPorCurso().clear());
        assertThrows(UnsupportedOperationException.class, () -> contexto.agenda().clear());
    }
}
