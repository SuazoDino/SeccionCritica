# Semana 13 aplicada a Sección Crítica: ingeniería de verificación de software

> *El eslabón crítico: de la construcción a la evolución.* Antes de evolucionar un sistema (Semanas 14 y 15), hay que poder verificarlo de forma continua: arnés de pruebas, dobles y métricas de mutación.
> SW707 Construcción de Software II, Semana 13.

Este documento aplica cada tema de la sesión al proyecto, en el orden de la presentación:

1. Pirámide de pruebas
2. Prueba unitaria efectiva (FIRST, AAA, aserciones)
3. Dobles de prueba
4. TDD
5. Cobertura y la ilusión de seguridad
6. Pruebas de mutación
7. Laboratorio de aislamiento
8. Reglas de oro

**Criterio de esta semana: implementar solo lo que el proyecto necesitaba.** Ya tenía un arnés sólido (Semana 12), así que solo se agregaron tres cosas, y cada una respondió a un hallazgo real:

| Se agregó | Por qué hacía falta |
|---|---|
| **Pruebas de mutación con PIT** | Medir si las pruebas detectan errores de verdad. El primer resultado fue **44,6 %**: la cobertura de 94,8 % escondía huecos |
| **Mínimo de cobertura de ramas (75 %) en el CI** | La cobertura de líneas sola es "métrica de vanidad"; ahora el pipeline también exige ramas |
| **Pruebas unitarias con dobles (Mockito) y del modelo** | Cerrar los huecos que reveló la mutación: casos límite de negocio, el token de recuperación y el aviso de cambio de contraseña |

## Resumen

| Indicador | Antes (fin de la Semana 12) | Después (Semana 13) |
|---|---|---|
| Pruebas automatizadas | 94 | **111** (0 fallos) |
| Cobertura de líneas | 94,8 % | **95,1 %** |
| Cobertura de ramas | 77,9 % (no se exigía) | **81,4 %** (el CI exige ≥ 75 %) |
| **Mutation score** (clases con pruebas unitarias) | **44,6 %** | **95,3 %** |
| Fuerza de las pruebas (mutantes eliminados de los cubiertos) | 88 % | **99,5 %** |
| Mutantes sobrevivientes | 12 | **1** (equivalente, §6.3) |
| Pruebas unitarias puras (sin Spring ni base de datos) | 11 | **28** |

---

## 1. La estratigrafía de las pruebas: economía y velocidad de feedback

> Diapositiva 2: la base son las pruebas unitarias (rápidas, aisladas, alto ROI), el medio las de integración (fronteras, bases de datos, APIs) y la punta las de sistema o E2E (alta fidelidad, pero lentas y frágiles).

Las 111 pruebas del proyecto, clasificadas por capa de la pirámide. Los tiempos son los reales de la última ejecución.

| Capa | Clases de prueba | Pruebas | Tiempo por prueba | Qué verifican |
|---|---|---|---|---|
| **Unitarias** (sin Spring ni base de datos) | `ModeloTest`, `ReglasMatriculaTest`, `CuentaServiceTest`, `VerificacionAcademicaServiceTest`, `SeccionTest` | **28** | ≈ 1 ms en el modelo y las reglas | Reglas de matrícula, lógica del modelo, contraseña y recuperación, resiliencia |
| **Unitarias de arquitectura** | `ArquitecturaTest` (ArchUnit) | 5 | Análisis de bytecode | Fronteras entre capas |
| **Integración de fronteras** | `StranglerFigVerificacionTest` (servidor HTTP real), `MatriculaServiceH2Test`, `MatriculaServicePostgresTest` (Testcontainers), `InicioServiceTest` | **45** | 35 ms (H2) a 220 ms (PostgreSQL) | Transacciones, `FOR UPDATE`, carreras con hilos, lista de espera, cliente HTTP |
| **Sistema / E2E** (pila HTTP completa con MockMvc) | `AccesoTest`, `FuncionesTest`, `PaginasTest`, `ServicioExternoCaidoTest` | **33** | 70 a 230 ms (7 s la del servicio caído, que espera los timeouts a propósito) | Login, CSRF, roles, recorrido de la demo, panel de administración, PDF |

**Diagnóstico:** antes de esta semana la pirámide estaba **casi invertida**: 11 pruebas unitarias frente a 78 de integración y sistema. El costo se veía en el feedback: la suite completa tarda cerca de un minuto, mientras que las 28 unitarias corren en milisegundos. Las pruebas de mutación lo hicieron evidente: la lógica de negocio solo estaba verificada desde arriba, por pruebas lentas, y tenía huecos que no se notaban. Se reforzó la base con 17 pruebas unitarias nuevas (§5 y §6).

**Decisión consciente:** las pruebas de integración contra PostgreSQL real **se mantienen**. El control de concurrencia (`SELECT … FOR UPDATE`, `SKIP LOCKED`) solo se puede verificar contra el motor real; ningún doble lo reemplaza.

---

## 2. Anatomía de una prueba unitaria efectiva

> Diapositiva 3: criterios FIRST, patrón AAA, y aserciones de estado frente a aserciones de comportamiento.

### 2.1 Criterios FIRST en el proyecto

| Criterio | Cómo se cumple | Evidencia |
|---|---|---|
| **F**ast (rápidas) | Las reglas y el modelo se prueban sin Spring ni base de datos | `ModeloTest`: 8 pruebas en 11 ms; `ReglasMatriculaTest`: 7 en 7 ms |
| **I**ndependent (independientes) | Cada prueba prepara su propio estado: `@BeforeEach` reinicia matrículas, listas de espera y contraseñas; los mocks se crean de nuevo en cada prueba | `ReglasMatriculaTestBase.reiniciar()`, `CuentaServiceTest.preparar()` |
| **R**epeatable (repetibles) | Fechas y relojes fijos en lugar del reloj del sistema; Testcontainers levanta el mismo PostgreSQL 17 en cualquier máquina; el servidor HTTP de prueba usa un puerto libre | `InicioServiceTest.VIERNES_11`, `DentroDelPlazo` recibe un `Clock`, `StranglerFigVerificacionTest` |
| **S**elf-validating (autovalidadas) | Todo termina en `assert…` o `verify(…)`; nada depende de mirar el log. El CI marca verde o rojo | 111 pruebas, 0 inspecciones manuales |
| **T**imely (oportunas) | Las pruebas se escriben con el código, no al final: cada función de la v1.1 entró con sus pruebas en el mismo commit | Historial de commits |

### 2.2 Patrón AAA (Arrange, Act, Assert)

Ejemplo de `CuentaServiceTest`:

```java
@BeforeEach
void preparar() {                                                     // Arrange (común)
    cuentas = mock(CuentaRepository.class);
    codificador = mock(PasswordEncoder.class);
    notificador = mock(Notificador.class);
    servicio = new CuentaService(cuentas, codificador, notificador, "https://portal.uni.pe");
    when(cuentas.buscar(1)).thenReturn(Optional.of(ANA));
    when(codificador.matches("Actual123", "hash-actual")).thenReturn(true);
}

@Test
void cambiarLaClaveGuardaElHashYAvisaUnaSolaVez() {
    servicio.cambiarClave(1, "Actual123", "NuevaClave9", "NuevaClave9");   // Act

    verify(cuentas).cambiarClave(1, "hash-NuevaClave9");                   // Assert de estado guardado
    verify(notificador, times(1)).avisarCambioDeClave(ANA);                // Assert de comportamiento
    verifyNoMoreInteractions(notificador);
}
```

### 2.3 El espectro de evaluación

| Tipo de aserción | Pregunta | Ejemplo en el proyecto |
|---|---|---|
| **De estado** | ¿Cómo quedó el sistema tras la acción? | Tras un retiro, el cupo subió en 1 y la vacante pasó al primero de la fila (`laVacanteLiberadaPasaAlPrimeroDeLaListaDeEspera`) |
| **De comportamiento** | ¿Qué llamó y con qué argumentos? | Al cambiar la contraseña se avisa **exactamente una vez** y a la cuenta correcta. Con una contraseña actual incorrecta **no se guarda nada ni se avisa** (`verifyNoInteractions(notificador)`) |

---

## 3. Matriz de diagnóstico: aislamiento mediante dobles de prueba

> Diapositiva 4: Dummy, Stub, Spy, Mock y Fake, de menor a mayor complejidad.

Los cinco tipos están presentes en el proyecto, cada uno donde corresponde:

| Doble | Dónde | Propósito |
|---|---|---|
| **Dummy** | `ReglasMatricula((ReglaMatricula) null)` en `ReglasMatriculaTest`: el parámetro de la regla de plazo se pasa vacío porque esa prueba no la usa | Rellenar un parámetro obligatorio que no se ejecuta |
| **Stub** | `when(cuentas.buscar(1)).thenReturn(Optional.of(ANA))` y `when(codificador.matches(…)).thenReturn(true)` en `CuentaServiceTest`; `VerificadorAcademicoDemo` en modo `ok` o `fallo` | Respuestas fijas para aserciones de estado |
| **Spy** | En `laFachadaEnrutaSegunLaFase`, dos verificadores que solo **registran** a qué estudiante atendieron (`alActual::add`, `alNuevo::add`) | Registrar llamadas y argumentos para comprobar el reparto del 30 % |
| **Mock** | `Notificador` en `CuentaServiceTest`: se verifica `times(1)`, `never()` y `verifyNoMoreInteractions` | Aserciones de comportamiento: falla si no recibe las llamadas exactas |
| **Fake** | **H2 en memoria** (en modo compatible con PostgreSQL) para la mayoría de pruebas de integración; un **servidor HTTP real** (`com.sun.net.httpserver`) que simula el sistema académico en `StranglerFigVerificacionTest` | Implementaciones operativas que sustituyen a la realidad |

**Decisión:** no se usa un *fake* para validar la concurrencia. Las mismas 18 pruebas corren contra H2 (rápido) y contra PostgreSQL real con Testcontainers (fiel), porque los bloqueos de fila de un motor no se pueden simular con otro.

---

## 4. El motor de diseño TDD

> Diapositiva 5: RED (diseñar la interfaz con una prueba que falla), GREEN (código mínimo) y REFACTOR (pagar deuda bajo la red de seguridad).

Casos del proyecto donde la prueba vino **primero** y diseñó la solución:

| Caso | RED | GREEN | REFACTOR |
|---|---|---|---|
| Interbloqueo en la lista de espera | `elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo` falla en H2 y PostgreSQL: el retiro espera más de 3 s | `FOR UPDATE SKIP LOCKED` para el candidato | Barrido periódico y regla de no saltarse la fila; el arnés siguió en verde |
| Estado de la oferta | `laOfertaAnticipaPorQueNoPuedesMatricularte` exige que la pantalla diga lo mismo que la matrícula | Evaluación de las reglas en la oferta | Las reglas pasaron a clases polimórficas (`ReglaMatricula`) y la prueba no cambió |
| Huecos detectados por mutación (esta semana) | Los mutantes sobrevivientes señalaron casos sin prueba: límite exacto de créditos, horarios contiguos, token aleatorio | Las pruebas nuevas los eliminan sin tocar el código de producción: el código era correcto, faltaba verificarlo | — |

La prueba como **herramienta de diseño**: `ReglaMatricula` recibe un `Solicitud` y devuelve un `Optional<Impedimento>`. Esa interfaz salió de querer probar cada regla **sin base de datos**: el contexto del estudiante se calcula una vez y las reglas quedan como objetos puros. Por eso hoy se prueban en milisegundos.

---

## 5. Análisis de cobertura y el peligro de la ilusión de seguridad

> Diapositiva 6: la cobertura de línea es superficial; la de rama es la métrica arquitectónica real. Un 100 % solo dice que cada línea se visitó.

| Métrica | Valor | Se exige en el CI |
|---|---|---|
| Cobertura de líneas | 95,1 % | ≥ 85 % |
| **Cobertura de ramas** | **81,4 %** | **≥ 75 %** (nuevo esta semana) |

**La ilusión, medida en el proyecto:** con 94,8 % de cobertura de líneas, el *mutation score* de la lógica de negocio con pruebas unitarias era **44,6 %**. Las líneas se ejecutaban, pero ninguna prueba unitaria verificaba que su resultado fuera correcto. El caso más claro fue el **límite de créditos**: la línea `if (s.curso().creditos() <= libres)` estaba cubierta, pero cambiar `<=` por `<` no hacía fallar ninguna prueba. Nadie probaba el caso de quedar **exactamente** en el máximo, que es un caso límite real: un alumno con 4 de 8 créditos que toma un curso de 4.

Por eso el CI ahora exige también cobertura de ramas, y la calidad de las aserciones se mide con mutación (§6).

---

## 6. Pruebas de mutación: probando al probador

> Diapositiva 7: se inyectan fallos (por ejemplo, cambiar `>` por `<`). Si la suite falla, el mutante muere; si sigue pasando, sobrevive. El *mutation score* mide la calidad real de las aserciones.

### 6.1 Herramienta y alcance

**PIT** (`pitest-maven` 1.30.2), configurado en el `pom.xml`. Se ejecuta bajo demanda, no en cada build, porque corre la suite una vez por mutante:

```bash
./mvnw test-compile org.pitest:pitest-maven:mutationCoverage
# Reporte: target/pit-reports/index.html (20 segundos)
```

| Alcance | Clases |
|---|---|
| Código mutado | Las 7 reglas de matrícula (`service.reglas.*`), `CuentaService`, `VerificadorEnrutado` y el modelo (`model.*`) |
| Pruebas que lo verifican | Solo las unitarias rápidas: `ReglasMatriculaTest`, `CuentaServiceTest`, `StranglerFigVerificacionTest` y `model.*Test` |
| Fuera del alcance | `Solicitudes` (unión con la base de datos), repositorios y controladores, que ya verifican las pruebas de integración |

### 6.2 Resultados

| Medición | Primera ejecución | Después de cerrar los huecos |
|---|---|---|
| Mutantes generados | 195 | 191 |
| **Eliminados (killed)** | 87 | **182** |
| **Sobrevivientes (survived)** | **12** | **1** |
| Sin cobertura unitaria | 96 | 8 |
| **Mutation score** | **44,6 %** | **95,3 %** |
| Fuerza de las pruebas | 88 % | **99,5 %** |

Mutantes sobrevivientes de la primera ejecución, y la prueba que los eliminó:

| Mutante sobreviviente | Riesgo real | Prueba que lo elimina |
|---|---|---|
| `LimiteDeCreditos`: `<=` cambiado por `<` | Un alumno que queda justo en su máximo sería rechazado | `llegarExactamenteAlMaximoDeCreditosEstaPermitido` |
| `BloqueHorario.cruzaPracticaCon`: límites `<` cambiados por `<=`, y "devolver siempre verdadero" | Clases contiguas (10–12 y 12–14) marcadas como cruce; o todo marcado como cruce | `soloLasPracticasQueSeSolapanSeCruzan` |
| `CuentaService.nuevoToken`: llamada a `SecureRandom.nextBytes` eliminada | **Enlaces de recuperación predecibles**: un hueco de seguridad que ninguna prueba vigilaba | `laRecuperacionEnviaUnEnlaceConElDominioConfigurado` (dos enlaces deben ser distintos y tener 43 caracteres Base64 URL) |
| `BloqueHorario.hora` y `formatear`: aritmética y textos alterados | Horarios mal mostrados en la oferta y en la constancia | `elHorarioSeFormateaConDiaYHoras` |
| `VerificadorEnrutado`: `porcentaje > 0` cambiado por `>= 0` | No se podría arrancar en fase T1 sin URL del sistema real | `enFaseT2ElServidorRealRecibeSoloSuParte` |
| `SeccionOferta.pocasVacantes`: límites | "Últimas vacantes" en secciones vacías | `ultimasVacantesSoloCuandoYaHayMatriculados` |

### 6.3 El mutante que queda: un mutante equivalente

En `FechaClave.cuando`, PIT cambia `d > 1` por `d >= 1`. **Ninguna prueba puede matarlo, porque no cambia el comportamiento**: el caso `d == 1` ya se resolvió una línea antes (`"Mañana"`). Es un *mutante equivalente*, un límite conocido de la técnica. Se documenta en lugar de forzar una prueba artificial.

---

## 7. Laboratorio: trazabilidad y aislamiento, con el código del proyecto

> Diapositiva 8: aislar la red con un stub o mock (`@patch`) y validar el comportamiento exacto (`assert_called_once_with`), aquí en Java con JUnit y Mockito.

| Diapositiva (Python / pytest) | Proyecto (Java / JUnit 5 + Mockito) |
|---|---|
| `procesar_pago` llama a `api_pagos.cobrar` | `CuentaService.cambiarClave` llama a `Notificador.avisarCambioDeClave` |
| `@patch('modulo.api_pagos')`: cero acoplamiento a la red | `mock(Notificador.class)` inyectado por constructor: sin correo ni red |
| `mock_api.cobrar.return_value = True` | `when(codificador.matches("Actual123", "hash-actual")).thenReturn(true)` |
| `assert_called_once_with(1, 100)` | `verify(notificador, times(1)).avisarCambioDeClave(ANA)` |

Y el caso negativo, que la diapositiva no muestra pero importa: si la contraseña actual es incorrecta, **no debe haber ninguna interacción**:

```java
assertThrows(ClaveInvalidaException.class, () -> servicio.cambiarClave(1, "otra-clave1", "NuevaClave9", "NuevaClave9"));
verify(cuentas, never()).cambiarClave(anyLong(), anyString());
verifyNoInteractions(notificador);
```

Para la red real, el proyecto va un paso más allá del mock: `StranglerFigVerificacionTest` levanta un **servidor HTTP real** en un puerto libre. Así verifica el contrato del sistema académico de punta a punta (JSON, códigos 200 y 500, y que un rechazo no se reintente), sin depender de internet.

---

## 8. Reglas de oro de verificación

> Diapositiva 9: manifiesto de construcción y el puente hacia los sistemas legacy.

| Regla | Aplicación en el proyecto |
|---|---|
| **1. Aislar para dominar** | Las reglas de negocio y el modelo se prueban sin infraestructura (28 pruebas unitarias en milisegundos). Los dobles se usan donde hay una frontera (correo, sistema académico) y **no** donde la realidad importa (concurrencia en PostgreSQL) |
| **2. Desconfiar del 100 %** | Con 94,8 % de líneas, el *mutation score* era 44,6 %. Ahora el CI exige ramas (≥ 75 %) y la mutación se mide: 95,3 % |
| **3. TDD como herramienta de diseño** | La interfaz `ReglaMatricula` (objetos puros con contexto precalculado) salió de querer probar cada regla sin base de datos. El interbloqueo se corrigió partiendo de una prueba en rojo |

**Puente hacia la Semana 14** (evolución del software: Strangler, costuras y caracterización). El proyecto ya tiene esas piezas:

| Concepto de la Semana 14 | Ya existe en el proyecto |
|---|---|
| Patrón Strangler | `VerificadorEnrutado`: fachada con fases T1, T2 y T3 (Semana 12) |
| Costuras (*seams*) | Las interfaces `VerificadorAcademico`, `Notificador` y `ReglaMatricula`, y el `Clock` de `DentroDelPlazo`: puntos donde se cambia el comportamiento sin editar a quien lo usa |
| Pruebas de caracterización | `laOfertaAnticipaPorQueNoPuedesMatricularte` congeló el comportamiento antes de convertir las reglas en clases |

---

## 9. Cómo reproducir

Desde `Prototipo/`:

```bash
./mvnw clean verify                                          # 111 pruebas + mínimos de líneas (85 %) y ramas (75 %)
./mvnw test-compile org.pitest:pitest-maven:mutationCoverage # pruebas de mutación → target/pit-reports/index.html
./mvnw test -Dtest='ModeloTest,ReglasMatriculaTest,CuentaServiceTest'   # solo la base de la pirámide (milisegundos)
```

| Archivo | Cambio de esta semana |
|---|---|
| `pom.xml` | Plugin PIT (alcance y reportes) y límite `BRANCH ≥ 0.75` en JaCoCo |
| `src/test/.../model/ModeloTest.java` | Nueva: 8 pruebas unitarias del modelo (horarios, vacantes, fechas, estudiante, cuenta) |
| `src/test/.../service/CuentaServiceTest.java` | Nueva: 8 pruebas con stubs y mocks (Mockito) |
| `src/test/.../service/reglas/ReglasMatriculaTest.java` | + límite exacto de créditos |
| `src/test/.../service/StranglerFigVerificacionTest.java` | + límites de la fachada de enrutamiento |
