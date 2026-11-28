# Código aplicado en Sección Crítica — Semanas 12 y 13 (v1.1)

**SW707 Construcción de Software II · Universidad Nacional de Ingeniería (FIIS)**
**Integrantes:** Suazo Zanabria Dino · Chavez Oliva Carlos

Este documento recopila el **código fuente real del repositorio** correspondiente a cada técnica aplicada de las **Semanas 12 y 13**. El análisis y las métricas completas se encuentran en [`semanas-12-13-calidad-y-verificacion.md`](semanas-12-13-calidad-y-verificacion.md).

---

## Parte I — Semana 12: Refactorización avanzada, arquitectura y *Strangler Fig*

### 1. *Replace Conditional with Polymorphism* + *Introduce Parameter Object*

**Problema resuelto:** Las reglas de matrícula eran una cadena de `if → throw` en `MatriculaCommandService` (complejidad 52) y estaban duplicadas en `MatriculaService.evaluar`. Se reemplazaron por una interfaz polimórfica (`ReglaMatricula`) con 7 clases y un *Parameter Object* (`Solicitud`).

#### 1.1 Interfaz y objetos de contrato
`Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/ReglaMatricula.java`

```java
package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;

public interface ReglaMatricula {
    /** @return el impedimento si la regla no se cumple; vacío si la solicitud la cumple */
    Optional<Impedimento> evaluar(Solicitud solicitud);
}
```

`Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/Solicitud.java` *(Parameter Object)*

```java
package pe.uni.seccioncritica.service.reglas;

import java.util.List;
import pe.uni.seccioncritica.model.Curso;
import pe.uni.seccioncritica.model.Seccion;
import pe.uni.seccioncritica.model.Sesion;

public record Solicitud(ContextoEstudiante contexto, Curso curso, Seccion seccion, List<Sesion> sesiones,
                        int enEspera, Origen origen) {

    public enum Origen {
        DIRECTA,
        DESDE_ESPERA,
        UNIRSE_A_ESPERA
    }
}
```

`Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/Impedimento.java`

```java
package pe.uni.seccioncritica.service.reglas;

import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.model.EstadoSeccion;

public record Impedimento(EstadoSeccion estado, String motivo, MatriculaRechazadaException excepcion) {
}
```

#### 1.2 Implementaciones concretas de reglas (2 de las 7 clases)
`Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/LimiteDeCreditos.java`

```java
package pe.uni.seccioncritica.service.reglas;

import java.util.Optional;
import pe.uni.seccioncritica.exception.CreditosExcedidosException;
import pe.uni.seccioncritica.model.EstadoSeccion;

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
```

`Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/DentroDelPlazo.java` *(regla agregada sin modificar las existentes; recibe un `Clock` inyectable para pruebas repetibles)*

```java
package pe.uni.seccioncritica.service.reglas;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import pe.uni.seccioncritica.exception.MatriculaRechazadaException;
import pe.uni.seccioncritica.model.EstadoSeccion;

class DentroDelPlazo implements ReglaMatricula {
    private final LocalDate inicio;
    private final LocalDate fin;
    private final Clock reloj;

    DentroDelPlazo(LocalDate inicio, LocalDate fin, Clock reloj) {
        this.inicio = inicio;
        this.fin = fin;
        this.reloj = reloj;
    }

    @Override
    public Optional<Impedimento> evaluar(Solicitud s) {
        var hoy = LocalDate.now(reloj);
        if (s.origen() == Solicitud.Origen.DESDE_ESPERA || (!hoy.isBefore(inicio) && !hoy.isAfter(fin)))
            return Optional.empty();
        var mensaje = hoy.isBefore(inicio)
                ? "La matrícula aún no empieza: abre el " + inicio + "."
                : "La matrícula cerró el " + fin + ".";
        return Optional.of(new Impedimento(EstadoSeccion.FUERA_DE_PLAZO, mensaje, new MatriculaRechazadaException(mensaje)));
    }
}
```

#### 1.3 Orquestador único de reglas (fuente única de verdad para matrícula, espera y oferta)
`Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/ReglasMatricula.java`

```java
@Component
public class ReglasMatricula {
    private final List<ReglaMatricula> reglas;

    @Autowired
    public ReglasMatricula(@Value("${seccioncritica.calendario.aplicar-plazo:false}") boolean aplicarPlazo,
                           @Value("${seccioncritica.calendario.matricula-inicio}") LocalDate inicio,
                           @Value("${seccioncritica.calendario.matricula-fin}") LocalDate fin) {
        this(aplicarPlazo ? new DentroDelPlazo(inicio, fin, Clock.system(ZoneId.of("America/Lima"))) : null);
    }

    ReglasMatricula(ReglaMatricula plazo) {
        var lista = new ArrayList<ReglaMatricula>();
        if (plazo != null) lista.add(plazo);
        lista.addAll(List.of(new CursoNoAprobado(), new UnaSeccionPorCurso(), new CupoDisponible(),
                new PrerrequisitoAprobado(), new LimiteDeCreditos(), new SinCruceDePracticas()));
        this.reglas = List.copyOf(lista);
    }

    public void exigir(Solicitud solicitud) {
        var impedimento = primero(solicitud);
        if (impedimento.isPresent()) throw impedimento.get().excepcion();
    }

    public Optional<Impedimento> primero(Solicitud solicitud) {
        return reglas.stream().map(r -> r.evaluar(solicitud)).flatMap(Optional::stream).findFirst();
    }

    public Optional<Impedimento> paraLaOferta(Solicitud solicitud) {
        Impedimento sinCupo = null;
        for (var regla : reglas) {
            var impedimento = regla.evaluar(solicitud);
            if (impedimento.isEmpty()) continue;
            if (!(regla instanceof CupoDisponible)) return impedimento;
            sinCupo = impedimento.get();
        }
        return Optional.ofNullable(sinCupo);
    }
}
```

#### 1.4 Uso en `MatriculaCommandService.matricular` (complejidad total de clase: 52 → 29)
`Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java`

```java
@Transactional(timeout = 10)
void matricular(long estudianteId, long seccionId) {
    var estudiante = bloquearEstudiante(estudianteId);
    var seccion = secciones.bloquear(seccionId)
            .orElseThrow(() -> new RecursoNoEncontradoException("la sección", seccionId));
    var solicitud = solicitudes.de(solicitudes.contexto(estudiante), seccion, Origen.DIRECTA);
    reglas.exigir(solicitud);
    inscribir(estudianteId, seccion, solicitud.curso(), Accion.MATRICULA, null);
}
```

#### 1.5 Tabla de reglas en `CuentaService` (McCabe: 11 → 7) y *Parameter Object* en administración
`Prototipo/src/main/java/pe/uni/seccioncritica/service/CuentaService.java`

```java
private static final List<ReglaClave> REGLAS_CLAVE = List.of(
        new ReglaClave(c -> c.length() < 8, "La contraseña debe tener al menos 8 caracteres."),
        new ReglaClave(c -> c.getBytes(StandardCharsets.UTF_8).length > 72,
                "La contraseña es demasiado larga (máximo 72 caracteres)."),
        new ReglaClave(c -> c.chars().noneMatch(Character::isLetter), "La contraseña debe combinar letras y números."),
        new ReglaClave(c -> c.chars().noneMatch(Character::isDigit), "La contraseña debe combinar letras y números."));

private static void validar(String clave, String confirmacion) {
    var texto = clave == null ? "" : clave;
    for (var regla : REGLAS_CLAVE)
        if (regla.incumple().test(texto)) throw new ClaveInvalidaException(regla.mensaje());
    if (!texto.equals(confirmacion)) throw new ClaveInvalidaException("Las contraseñas no coinciden.");
}
```

`Prototipo/src/main/java/pe/uni/seccioncritica/model/NuevaSeccion.java` *(reemplaza 9 parámetros primitivos sueltos)*

```java
package pe.uni.seccioncritica.model;

public record NuevaSeccion(Long cursoId, String nombre, Integer cupo,
                           Integer teoriaDia, String teoriaInicio, String teoriaFin,
                           Integer practicaDia, String practicaInicio, String practicaFin) {
}
```

---

### 2. *Extract Method* guiado por Índice de Mantenibilidad (MI: 58,3 → 81,9)

**Problema resuelto:** `ConstanciaService.generar` tenía McCabe = 5 (sano), pero 61 líneas y MI = 58,3 (bajo). Se descompuso en métodos cohesivos.

`Prototipo/src/main/java/pe/uni/seccioncritica/service/ConstanciaService.java`

```java
@Transactional(readOnly = true)
public byte[] generar(long estudianteId) {
    var estudiante = matricula.estudiante(estudianteId);
    var inscripciones = matricula.inscripciones(estudianteId);
    if (inscripciones.isEmpty())
        throw new DatosInvalidosException("Aún no tienes matrículas: la constancia se emite cuando confirmas al menos un curso.");
    var horarios = matricula.agenda(estudianteId).stream().collect(groupingBy(EventoAgenda::codigo));
    int creditos = matricula.creditos(estudianteId);

    var salida = new ByteArrayOutputStream();
    var documento = new Document(PageSize.A4, 54, 54, 60, 54);
    PdfWriter.getInstance(documento, salida);
    documento.addTitle("Constancia de matrícula " + calendario.periodo() + " · " + estudiante.codigo());
    documento.addAuthor("Sección Crítica");
    documento.open();
    encabezado(documento);
    documento.add(datosDelEstudiante(estudiante, creditos));
    documento.add(tablaDeCursos(inscripciones, horarios, creditos));
    documento.add(espaciado(new Paragraph(
            "Esta constancia refleja las matrículas vigentes al momento de su emisión. Un retiro posterior la deja "
                    + "sin efecto para ese curso; emite una nueva desde el portal cuando la necesites.",
            fuente(8, Font.NORMAL, GRIS)), 28, 0));
    documento.close();
    return salida.toByteArray();
}

private void encabezado(Document documento) {
    documento.add(new Paragraph("SECCIÓN CRÍTICA", fuente(10, Font.BOLD, VERDE)));
    documento.add(espaciado(new Paragraph("Constancia de matrícula", fuente(22, Font.BOLD, TINTA)), 4, 2));
    documento.add(new Paragraph("Período académico " + calendario.periodo(), fuente(11, Font.NORMAL, GRIS)));
}

private static PdfPTable datosDelEstudiante(Estudiante estudiante, int creditos) {
    var datos = new PdfPTable(new float[]{1.3f, 3f});
    datos.setWidthPercentage(100);
    datos.setSpacingBefore(20);
    fila(datos, "Estudiante", estudiante.nombre());
    fila(datos, "Código", estudiante.codigo());
    fila(datos, "Créditos matriculados", creditos + " de " + estudiante.maxCreditos() + " permitidos");
    fila(datos, "Fecha de emisión", ZonedDateTime.now(Movimiento.ZONA).format(EMISION) + " (hora de Lima)");
    return datos;
}

private static PdfPTable tablaDeCursos(List<Inscripcion> inscripciones, Map<String, List<EventoAgenda>> horarios,
                                       int creditos) {
    var tabla = new PdfPTable(new float[]{1.1f, 2.6f, 0.9f, 3.2f, 0.9f});
    tabla.setWidthPercentage(100);
    tabla.setSpacingBefore(24);
    tabla.setHeaderRows(1);
    for (var titulo : List.of("Código", "Curso", "Sección", "Horario", "Créditos")) {
        var celda = celda(titulo, fuente(9, Font.BOLD, Color.WHITE));
        celda.setBackgroundColor(VERDE);
        tabla.addCell(celda);
    }
    for (var i : inscripciones) filaDeCurso(tabla, i, horarios.getOrDefault(i.codigo(), List.of()));
    var total = celda("Total de créditos", fuente(9, Font.BOLD, TINTA));
    total.setColspan(4);
    total.setBackgroundColor(FONDO);
    tabla.addCell(total);
    var suma = centrada(String.valueOf(creditos), fuente(9, Font.BOLD, TINTA));
    suma.setBackgroundColor(FONDO);
    tabla.addCell(suma);
    return tabla;
}
```

---

### 3. Patrón *Strangler Fig* (Fachada de enrutamiento T1 / T2 / T3)

`Prototipo/src/main/java/pe/uni/seccioncritica/service/VerificadorEnrutado.java`

```java
@Primary
@Component
class VerificadorEnrutado implements VerificadorAcademico {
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
```

`Prototipo/src/main/java/pe/uni/seccioncritica/service/VerificadorAcademicoHttp.java` *(cliente nuevo)*

```java
@Component
class VerificadorAcademicoHttp implements VerificadorAcademico {
    record Respuesta(boolean habilitado, String motivo) { }

    private final RestClient cliente;
    private final boolean configurado;

    VerificadorAcademicoHttp(@Value("${verificacion.http.url:}") String url,
                             @Value("${verificacion.http.timeout-conexion:1s}") Duration timeoutConexion) {
        this.configurado = !url.isBlank();
        var http = HttpClient.newBuilder().connectTimeout(timeoutConexion).build();
        this.cliente = RestClient.builder()
                .baseUrl(configurado ? url : "http://sin-configurar.invalid")
                .requestFactory(new JdkClientHttpRequestFactory(http))
                .build();
    }

    boolean configurado() { return configurado; }

    @Override
    public void verificar(long estudianteId) {
        if (!configurado) throw new IllegalStateException("verificacion.http.url no está configurada");
        var respuesta = cliente.get().uri("/estudiantes/{id}/habilitacion", estudianteId)
                .retrieve().body(Respuesta.class);
        if (respuesta == null) throw new IllegalStateException("El sistema académico respondió vacío");
        if (!respuesta.habilitado()) throw new EstudianteNoHabilitadoException(respuesta.motivo());
    }
}
```

---

### 4. Verificación automática de fronteras de arquitectura (ArchUnit)

`Prototipo/src/test/java/pe/uni/seccioncritica/arquitectura/ArquitecturaTest.java`

```java
package pe.uni.seccioncritica.arquitectura;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ArquitecturaTest {
    private static final String RAIZ = "pe.uni.seccioncritica";
    private static JavaClasses clases;

    @BeforeAll
    static void importarClases() {
        clases = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages(RAIZ);
    }

    @Test
    @DisplayName("Las capas solo dependen hacia abajo")
    void capasRespetanLaDireccionDeDependencias() {
        layeredArchitecture()
                .consideringOnlyDependenciesInLayers()
                .layer("Controller").definedBy(RAIZ + ".controller..")
                .layer("Seguridad").definedBy(RAIZ + ".seguridad..")
                .layer("Service").definedBy(RAIZ + ".service..")
                .layer("Repository").definedBy(RAIZ + ".repository..")
                .layer("Model").definedBy(RAIZ + ".model..")
                .layer("Exception").definedBy(RAIZ + ".exception..")
                .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
                .whereLayer("Seguridad").mayOnlyBeAccessedByLayers("Controller")
                .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller")
                .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service", "Seguridad")
                .check(clases);
    }

    @Test
    @DisplayName("El modelo no depende de otras capas ni de Spring")
    void modeloEsIndependiente() {
        noClasses().that().resideInAPackage(RAIZ + ".model..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        RAIZ + ".controller..", RAIZ + ".service..", RAIZ + ".repository..",
                        RAIZ + ".seguridad..", RAIZ + ".exception..", "org.springframework..")
                .check(clases);
    }

    @Test
    @DisplayName("Los controladores no usan JDBC directamente")
    void controladoresNoTocanLaBaseDeDatos() {
        noClasses().that().resideInAPackage(RAIZ + ".controller..")
                .should().dependOnClassesThat().resideInAnyPackage("org.springframework.jdbc..", "java.sql..")
                .check(clases);
    }

    @Test
    @DisplayName("No hay ciclos entre paquetes")
    void sinCiclosEntrePaquetes() {
        slices().matching(RAIZ + ".(*)..").should().beFreeOfCycles().check(clases);
    }
}
```

---

### 5. Pipeline CI y *Quality Gate* (GitHub Actions + SonarCloud)

`.github/workflows/ci.yml`

```yaml
name: CI
on:
  push:
    branches: [main]
  pull_request:

jobs:
  pruebas:
    name: Pruebas, arquitectura y cobertura
    runs-on: ubuntu-latest
    defaults:
      run:
        working-directory: Prototipo
    env:
      SONAR_TOKEN: ${{ secrets.SONAR_TOKEN }}
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
          cache: maven
      - name: Compilar y probar (111 pruebas + ArchUnit + JaCoCo líneas ≥ 85 % y ramas ≥ 75 %)
        run: ./mvnw -B -ntp verify
      - name: Análisis estático y puerta de calidad (SonarCloud)
        if: ${{ env.SONAR_TOKEN != '' }}
        run: ./mvnw -B -ntp sonar:sonar -Dsonar.qualitygate.wait=true
```

---

## Parte II — Semana 13: Verificación, dobles, TDD, cobertura de ramas y mutación

### 6. Prueba unitaria (FIRST + AAA) con *Stubs* y *Mocks* (Mockito)

Verifica tanto **estado guardado** como **comportamiento exacto** (`verify(..., times(1))` y `verifyNoInteractions`) y mata el mutante crítico de PIT que borraba `SecureRandom.nextBytes`.

`Prototipo/src/test/java/pe/uni/seccioncritica/service/CuentaServiceTest.java`

```java
class CuentaServiceTest {
    static final Cuenta ANA = new Cuenta(1, "20230001A", "Ana Torres", "ana.torres@uni.pe", "hash-actual", false);

    CuentaRepository cuentas;
    PasswordEncoder codificador;
    Notificador notificador;
    CuentaService servicio;

    @BeforeEach
    void preparar() {                                                               // Arrange
        cuentas = mock(CuentaRepository.class);
        codificador = mock(PasswordEncoder.class);
        notificador = mock(Notificador.class);
        servicio = new CuentaService(cuentas, codificador, notificador, "https://portal.uni.pe");
        when(cuentas.buscar(1)).thenReturn(Optional.of(ANA));                       // Stub
        when(codificador.matches("Actual123", "hash-actual")).thenReturn(true);     // Stub
        when(codificador.encode(anyString())).thenAnswer(i -> "hash-" + i.getArgument(0));
    }

    @Test
    void cambiarLaClaveGuardaElHashYAvisaUnaSolaVez() {
        servicio.cambiarClave(1, "Actual123", "NuevaClave9", "NuevaClave9");        // Act

        verify(cuentas).cambiarClave(1, "hash-NuevaClave9");                        // Assert (estado)
        verify(cuentas).anularRecuperaciones(1);
        verify(notificador, times(1)).avisarCambioDeClave(ANA);                     // Assert (Mock / comportamiento)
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
    void laRecuperacionEnviaUnEnlaceConElDominioConfigurado() {
        when(cuentas.buscarPorCodigo("20230001A")).thenReturn(Optional.of(ANA));
        var enlace = servicio.solicitarRecuperacion("  20230001A ").orElseThrow();
        var otro = servicio.solicitarRecuperacion("20230001A").orElseThrow();

        // Mata el mutante de PIT que borraba SecureRandom.nextBytes: dos tokens jamás pueden repetirse.
        assertNotEquals(enlace, otro);
        assertTrue(enlace.substring(enlace.indexOf("token=") + 6).matches("[A-Za-z0-9_-]{43}"));
        verify(cuentas, times(2)).registrarRecuperacion(argThat(h -> h.length() == 64), eq(1L), any());
        verify(notificador).enviarRecuperacion(ANA, enlace);
        verify(notificador).enviarRecuperacion(ANA, otro);
    }
}
```

---

### 7. *Dummy*, pruebas unitarias puras sin BD y caso límite de créditos

`Prototipo/src/test/java/pe/uni/seccioncritica/service/reglas/ReglasMatriculaTest.java`

```java
class ReglasMatriculaTest {
    // Dummy: la regla de plazo se pasa null porque estas pruebas no la evalúan.
    final ReglasMatricula reglas = new ReglasMatricula((ReglaMatricula) null);

    @Test
    void llegarExactamenteAlMaximoDeCreditosEstaPermitido() {
        // Mata el mutante de PIT que cambiaba <= por < en LimiteDeCreditos.
        // Luis tiene 8 de máximo: con 4 matriculados, un curso de 4 lo deja justo en 8 (permitido); uno de 5, no.
        var conCuatro = contexto(Set.of(), Map.of(), 4, List.of());
        assertTrue(reglas.primero(pedir(conCuatro, PROGRAMACION, LIBRE, List.of(), 0, Origen.DIRECTA)).isEmpty());
        assertEquals("Necesitas 5 créditos y te quedan 4.",
                reglas.primero(pedir(conCuatro, CONSTRUCCION, LIBRE, List.of(), 0, Origen.DIRECTA)).orElseThrow().motivo());
    }

    @Test
    void elPlazoDeMatriculaSeAplicaSoloSiSeConfigura() {
        var inicio = LocalDate.of(2026, 11, 16);
        var fin = LocalDate.of(2026, 12, 11);
        var lima = ZoneId.of("America/Lima");
        var enero = Clock.fixed(LocalDate.of(2027, 1, 5).atStartOfDay(lima).toInstant(), lima);
        var conPlazo = new ReglasMatricula(new DentroDelPlazo(inicio, fin, enero));

        var directa = pedir(NUEVO, PROGRAMACION, LIBRE, List.of(), 0, Origen.DIRECTA);
        var cerrada = conPlazo.primero(directa).orElseThrow();
        assertEquals(EstadoSeccion.FUERA_DE_PLAZO, cerrada.estado());
        assertEquals("La matrícula cerró el 2026-12-11.", cerrada.motivo());
    }
}
```

---

### 8. *Spy* y *Fake* (servidor HTTP real embebido)

`Prototipo/src/test/java/pe/uni/seccioncritica/service/StranglerFigVerificacionTest.java`

```java
// Fake: servidor HTTP real en puerto libre que simula el sistema académico sin internet.
@BeforeEach
void levantarSistemaAcademico() throws IOException {
    servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    servidor.createContext("/estudiantes/", intercambio -> {
        llamadas.incrementAndGet();
        var id = intercambio.getRequestURI().getPath().split("/")[2];
        int estado = 200;
        String cuerpo = switch (id) {
            case "1" -> "{\"habilitado\": true}";
            case "2" -> "{\"habilitado\": false, \"motivo\": \"Tienes una deuda pendiente con tesorería.\"}";
            default -> { estado = 500; yield "{}"; }
        };
        var bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        intercambio.getResponseHeaders().add("Content-Type", "application/json");
        intercambio.sendResponseHeaders(estado, bytes.length);
        try (var salida = intercambio.getResponseBody()) { salida.write(bytes); }
    });
    servidor.start();
    url = "http://127.0.0.1:" + servidor.getAddress().getPort();
}

// Spy: dos lambdas que registran qué estudiantes fueron enviados a cada lado en fase T2 (30 %).
@Test
void laFachadaEnrutaSegunLaFase() {
    var alActual = new ArrayList<Long>();
    var alNuevo = new ArrayList<Long>();
    VerificadorAcademico actual = alActual::add;
    VerificadorAcademico nuevo = alNuevo::add;

    var t1 = new VerificadorEnrutado(actual, nuevo, 0);
    var t2 = new VerificadorEnrutado(actual, nuevo, 30);
    var t3 = new VerificadorEnrutado(actual, nuevo, 100);
    assertEquals(List.of("T1", "T2", "T3"), List.of(t1.fase(), t2.fase(), t3.fase()));

    for (long id = 0; id < 100; id++) t2.verificar(id);
    assertEquals(30, alNuevo.size(), "30 % de los estudiantes al nuevo");
    assertEquals(70, alActual.size());
    assertTrue(t2.vaAlNuevo(129) && !t2.vaAlNuevo(130), "el reparto es estable por estudiante");
}
```

---

### 9. TDD contra interbloqueo de concurrencia (`FOR UPDATE SKIP LOCKED`) y Prueba de caracterización

#### 9.1 Prueba TDD (RED → GREEN → REFACTOR) ejecutada sobre H2 y PostgreSQL 17 real (Testcontainers)
`Prototipo/src/test/java/pe/uni/seccioncritica/service/ReglasMatriculaTestBase.java`

```java
@Test
void elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo() throws Exception {
    service.matricular(1, 4);
    service.unirseEspera(3, 4);
    var mariaBloqueada = new CountDownLatch(1);
    var retiroTerminado = new CountDownLatch(1);

    try (var executor = Executors.newSingleThreadExecutor()) {
        // Otra transacción de María: la bloquea, espera a que termine el retiro y luego bloquea la sección.
        var operacionDeMaria = executor.submit(() -> new TransactionTemplate(transacciones).executeWithoutResult(t -> {
            db.queryForList("SELECT id FROM estudiante WHERE id = 3 FOR UPDATE");
            mariaBloqueada.countDown();
            try { assertTrue(retiroTerminado.await(10, TimeUnit.SECONDS)); }
            catch (InterruptedException e) { throw new IllegalStateException(e); }
            db.queryForList("SELECT id FROM seccion WHERE id = 4 FOR UPDATE");
        }));
        assertTrue(mariaBloqueada.await(10, TimeUnit.SECONDS));

        // Sin SKIP LOCKED esto quedaba en deadlock (> 3 s). Con SKIP LOCKED termina al instante.
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(3), () -> service.retirar(1, 4));
        retiroTerminado.countDown();
        operacionDeMaria.get(10, TimeUnit.SECONDS);
    }

    assertEquals(1, cupos(4), "la vacante quedó libre pero reservada para la fila");
    assertEquals(1, service.atenderListasDeEspera());
    assertEquals(0, cupos(4));
    assertEquals(5, service.creditos(3));
}
```

#### 9.2 Solución GREEN en repositorio y comando
`Prototipo/src/main/java/pe/uni/seccioncritica/repository/EstudianteRepository.java`

```java
public Optional<Estudiante> bloquearSiLibre(long id) {
    return db.sql("SELECT * FROM estudiante WHERE id = ? FOR UPDATE SKIP LOCKED")
            .param(id).query(Estudiante.class).optional();
}
```

`Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java`

```java
private List<Long> asignarDesdeEspera(long seccionId) {
    var asignados = new ArrayList<Long>();
    while (true) {
        var seccion = secciones.bloquear(seccionId).orElseThrow();
        if (seccion.agotada()) break;
        var siguiente = esperas.primero(seccionId);
        if (siguiente.isEmpty()) break;
        long candidato = siguiente.get();
        var libre = estudiantes.bloquearSiLibre(candidato);
        if (libre.isEmpty()) {
            log.info("evento=vacante_reservada_para_espera seccionId={} candidatoOcupado={}", seccionId, candidato);
            break;
        }
        esperas.quitar(candidato, seccionId);
        var solicitud = solicitudes.de(solicitudes.contexto(libre.get()), seccion, Origen.DESDE_ESPERA);
        try {
            reglas.exigir(solicitud);
            inscribir(candidato, seccion, solicitud.curso(), Accion.ASIGNADA, null);
            asignados.add(candidato);
        } catch (MatriculaRechazadaException e) {
            historial.registrar(candidato, seccionId, Accion.DESCARTADA, e.getMessage());
        }
    }
    return asignados;
}
```

#### 9.3 Prueba de caracterización (escrita antes de refactorizar las reglas a polimorfismo)
`Prototipo/src/test/java/pe/uni/seccioncritica/service/ReglasMatriculaTestBase.java`

```java
@Test
void laOfertaAnticipaPorQueNoPuedesMatricularte() {
    service.matricular(2, 1);                       // Luis: Programación I A, 4 de 8 créditos
    db.update("UPDATE seccion SET cupo_disponible = 0 WHERE id = 5");
    var estados = new java.util.HashMap<Long, EstadoSeccion>();
    var motivos = new java.util.HashMap<Long, String>();
    service.oferta(2).forEach(c -> c.secciones().forEach(o -> {
        estados.put(o.seccion().id(), o.estado());
        motivos.put(o.seccion().id(), o.motivo());
    }));
    assertEquals(EstadoSeccion.MATRICULADO, estados.get(1L));
    assertEquals(EstadoSeccion.OTRA_SECCION, estados.get(6L));
    assertEquals(EstadoSeccion.CRUCE, estados.get(3L));
    assertEquals(EstadoSeccion.EXCEDE_CREDITOS, estados.get(4L));
    assertEquals(EstadoSeccion.LLENA, estados.get(5L));

    // Lo que la oferta anticipa coincide con lo que la matrícula rechaza.
    assertThrows(CruceDeHorarioException.class, () -> service.matricular(2, 3));
    assertThrows(CreditosExcedidosException.class, () -> service.matricular(2, 4));
}
```

---

### 10. Cobertura de líneas + ramas (JaCoCo) y Pruebas de mutación (PIT)

#### 10.1 Configuración Maven (`Prototipo/pom.xml`)

```xml
<!-- Umbrales exigidos automáticamente en `mvnw verify` (JaCoCo) -->
<plugin>
    <groupId>org.jacoco</groupId>
    <artifactId>jacoco-maven-plugin</artifactId>
    <version>${jacoco.version}</version>
    <executions>
        <execution>
            <id>verificar-cobertura</id>
            <phase>verify</phase>
            <goals><goal>check</goal></goals>
            <configuration>
                <rules>
                    <rule>
                        <element>BUNDLE</element>
                        <limits>
                            <limit>
                                <counter>LINE</counter>
                                <value>COVEREDRATIO</value>
                                <minimum>0.85</minimum>
                            </limit>
                            <limit>
                                <counter>BRANCH</counter>
                                <value>COVEREDRATIO</value>
                                <minimum>0.75</minimum>
                            </limit>
                        </limits>
                    </rule>
                </rules>
            </configuration>
        </execution>
    </executions>
</plugin>

<!-- Pruebas de mutación con PIT (subió Mutation Score de 44,6 % a 95,3 %) -->
<plugin>
    <groupId>org.pitest</groupId>
    <artifactId>pitest-maven</artifactId>
    <version>${pitest.version}</version>
    <configuration>
        <targetClasses>
            <param>pe.uni.seccioncritica.service.reglas.*</param>
            <param>pe.uni.seccioncritica.service.CuentaService</param>
            <param>pe.uni.seccioncritica.service.VerificadorEnrutado</param>
            <param>pe.uni.seccioncritica.model.*</param>
        </targetClasses>
        <excludedClasses>
            <param>pe.uni.seccioncritica.service.reglas.Solicitudes</param>
        </excludedClasses>
        <targetTests>
            <param>pe.uni.seccioncritica.service.reglas.*Test</param>
            <param>pe.uni.seccioncritica.service.CuentaServiceTest</param>
            <param>pe.uni.seccioncritica.service.StranglerFigVerificacionTest</param>
            <param>pe.uni.seccioncritica.model.*Test</param>
        </targetTests>
    </configuration>
</plugin>
```

#### 10.2 Pruebas unitarias de casos límite que eliminaron mutantes sobrevivientes de PIT
`Prototipo/src/test/java/pe/uni/seccioncritica/model/ModeloTest.java`

```java
@Test
void soloLasPracticasQueSeSolapanSeCruzan() {
    // Mata mutantes de PIT que cambiaban < por <= en BloqueHorario.cruzaPracticaCon.
    assertTrue(PRACTICA_10_12.cruzaPracticaCon(practica(3, 660, 780)), "11–13 se solapa con 10–12");
    assertTrue(PRACTICA_10_12.cruzaPracticaCon(practica(3, 540, 660)), "9–11 se solapa con 10–12");
    assertFalse(PRACTICA_10_12.cruzaPracticaCon(practica(3, 720, 840)), "contiguas (12:00) no se cruzan");
    assertFalse(PRACTICA_10_12.cruzaPracticaCon(practica(3, 480, 600)), "contiguas (10:00) no se cruzan");
    assertFalse(PRACTICA_10_12.cruzaPracticaCon(practica(4, 600, 720)), "otro día");
    var teoria = new EventoAgenda(9, TipoSesion.TEORIA, 3, 600, 720, 2, "MA201", "Matemática discreta", "A");
    assertFalse(PRACTICA_10_12.cruzaPracticaCon(teoria), "con teoría no cuenta");
}

@Test
void ultimasVacantesSoloCuandoYaHayMatriculados() {
    // Mata mutantes en bordes de SeccionOferta.pocasVacantes().
    assertFalse(oferta(2, 2, 0).pocasVacantes(), "2 de 2 libres: sección vacía");
    assertFalse(oferta(1, 1, 0).pocasVacantes(), "cupo 1 aún libre: nadie se matriculó todavía");
    assertTrue(oferta(3, 1, 0).pocasVacantes(), "queda 1");
    assertTrue(oferta(40, 10, 0).pocasVacantes(), "un cuarto del cupo");
    assertFalse(oferta(40, 11, 0).pocasVacantes());
    assertFalse(oferta(3, 1, 2).pocasVacantes(), "reservada para la fila: no está abierta");
}
```

