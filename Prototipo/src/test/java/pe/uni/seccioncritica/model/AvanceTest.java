package pe.uni.seccioncritica.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class AvanceTest {

    private static Curso curso(long id, int creditos, Integer ciclo, boolean electivo) {
        return new Curso(id, "C" + id, "Curso " + id, creditos, null, ciclo, electivo);
    }

    @Test
    void agrupaLosAprobadosPorCicloYDejaLosElectivosAlFinal() {
        var avance = new Avance(List.of(curso(3, 4, 2, false), curso(1, 3, 1, false), curso(2, 5, 1, false),
                curso(4, 3, 9, true), curso(5, 2, null, false)), List.of(), List.of(), List.of());

        var grupos = avance.aprobadosPorCiclo();

        assertThat(grupos).extracting(Avance.GrupoCiclo::titulo).containsExactly("Ciclo 1", "Ciclo 2", "Electivos y otros");
        assertThat(grupos.get(0).cursos()).extracting(Curso::id).containsExactly(1L, 2L);
        assertThat(grupos.get(0).creditos()).isEqualTo(8);
        assertThat(grupos.get(2).creditos()).isEqualTo(5);
    }

    @Test
    void sinCicloNiAprobados() {
        assertThat(new Avance(List.of(), List.of(), List.of(), List.of()).aprobadosPorCiclo()).isEmpty();
        var soloSinCiclo = new Avance(List.of(curso(1, 3, null, false)), List.of(), List.of(), List.of());
        assertThat(soloSinCiclo.aprobadosPorCiclo()).extracting(Avance.GrupoCiclo::titulo).containsExactly("Cursos");
    }
}
