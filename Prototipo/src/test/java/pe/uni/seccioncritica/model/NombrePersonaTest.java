package pe.uni.seccioncritica.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NombrePersonaTest {

    @Test
    void apellidosPrimeroConComa() {
        assertThat(NombrePersona.primerNombre("Torres Ríos, Ana Lucía")).isEqualTo("Ana");
        assertThat(NombrePersona.iniciales("Torres Ríos, Ana Lucía")).isEqualTo("AT");
        assertThat(NombrePersona.primerNombre("  suazo  ,  dino ")).isEqualTo("dino");
        assertThat(NombrePersona.iniciales("  suazo  ,  dino ")).isEqualTo("DS");
    }

    @Test
    void sinComaSeLeeComoNombresYApellidos() {
        assertThat(NombrePersona.primerNombre("Ana Torres")).isEqualTo("Ana");
        assertThat(NombrePersona.iniciales("Ana Lucía Torres")).isEqualTo("AT");
        assertThat(NombrePersona.iniciales("Ana")).isEqualTo("A");
    }

    @Test
    void casosVacios() {
        assertThat(NombrePersona.primerNombre(null)).isEmpty();
        assertThat(NombrePersona.primerNombre("   ")).isEmpty();
        assertThat(NombrePersona.iniciales(null)).isEqualTo("?");
        assertThat(NombrePersona.iniciales("")).isEqualTo("?");
        assertThat(NombrePersona.iniciales("Torres,")).isEqualTo("T");
        assertThat(NombrePersona.iniciales(", Ana")).isEqualTo("A");
        assertThat(NombrePersona.primerNombre("Torres,")).isEmpty();
    }

    @Test
    void elAlumnoYElListadoUsanLaMismaLectura() {
        var alumno = new Estudiante(1, "Flores Quispe, María", "20230003C", 24, "Software", 8);
        assertThat(alumno.primerNombre()).isEqualTo("María");
        assertThat(alumno.iniciales()).isEqualTo("MF");
        var fila = new AlumnoResumen(1, "20230003C", "Flores Quispe, María", 24, null, false, 0, true);
        assertThat(fila.iniciales()).isEqualTo("MF");
    }
}
