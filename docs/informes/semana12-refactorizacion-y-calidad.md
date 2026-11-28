# Semana 12 aplicada a Sección Crítica: refactorización avanzada y gestión de deuda técnica (v1.1)

> *"Mejorar la estructura interna del código sin alterar su comportamiento observable."*
> SW707 Construcción de Software II, Semana 12.

Este documento aplica al proyecto cada tema de la sesión, en el mismo orden de la presentación:

1. Olores de código
2. Catálogo de Fowler
3. Deuda técnica y métricas de mantenibilidad
4. Red de pruebas
5. Strangler Fig
6. Análisis estático
7. Demostración de antes y después
8. Decálogo de calidad

Todo lo que se describe está **implementado y probado en el repositorio**. Parte de la v1.0 entregada en el parcial y llega a la **v1.1** actual. Las cifras están medidas sobre el código, y el §10 explica cómo reproducirlas.

## Resumen

| Indicador | v1.0 (parcial) | v1.1 (actual) | Referencia de la sesión |
|---|---|---|---|
| Pruebas automatizadas | 37 | **94** (0 fallos) | Arnés de pruebas antes de refactorizar |
| Cobertura de líneas (JaCoCo) | no medida | **94,8 %** | Umbral del proyecto: 85 % |
| Cobertura de ramas | no medida | **77,9 %** | — |
| Complejidad ciclomática máxima por método | menor que 10 | **9** | < 10 = sano |
| Métodos en zona de riesgo de McCabe (11–20) | 0 | **0** (llegaron a 3 y se refactorizaron) | 0 |
| Índice de Mantenibilidad promedio por método | no medido | **122,4** en la escala original (71,6 de 100) | > 85 = excelente |
| Métodos con MI bajo (< 65) | no medido | **0** (había 1 y se refactorizó) | 0 |
| Reglas de matrícula | cadena de `if`, copiada en dos clases | **7 clases** `ReglaMatricula` compartidas | Replace Conditional with Polymorphism |
| Verificación académica | solo simulada | **Fachada de enrutamiento** entre el simulado y el cliente HTTP real (fase T1) | Strangler Fig |
| Reglas de arquitectura automatizadas | 0 | **5** (ArchUnit) | Fronteras explícitas |
| Pipeline | no había | **GitHub Actions** con pruebas, arquitectura, cobertura mínima y **puerta de calidad de SonarCloud** | Bloqueo automático mediante Quality Gates |

---

## 1. Contexto: qué cambió desde la v1.0

La v1.0 era un monolito web en capas (`controller → service → repository → model`) con matrícula concurrente y control de cupos mediante `SELECT … FOR UPDATE`. La v1.1 agrega funciones sobre esa arquitectura y aplica todo lo de esta sesión.

| Área | Qué se agregó | Commits |
|---|---|---|
| Acceso | Activación de cuenta, bloqueo tras 5 intentos, sesión de 30 minutos, cookie "recordarme" con clave configurable | `b93e79a`, `b540f70` |
| Matrícula | Lista de espera con asignación automática, historial, constancia PDF | `4e7f1ff`, `1b4be6a` |
| Administración | Panel con rol `ADMIN`: ocupación de cupos, cambio de cupo, cursos, secciones y alumnos | `4e7f1ff` |
| Interfaz | Oferta que anticipa por qué no se puede tomar una sección, portal del estudiante (Inicio, Mi perfil), logo | `748266a`, `82de908`, `dd7d920` |
| Calidad (Semana 12) | CI, cobertura, ArchUnit, refactorizaciones medidas, `ReglaMatricula`, Strangler Fig, SonarCloud | `2ccf669`, `5b5e52e`, `a4693e4`, `f2d07a8` y el commit de este documento |

| Capa | Archivos | Líneas (sin líneas en blanco) |
|---|---|---|
| `controller/` | 6 | 431 |
| `service/` (incluye `service/reglas/`) | 28 | 1489 |
| `repository/` | 8 | 473 |
| `model/` | 24 | 273 |
| `seguridad/` | 7 | 242 |
| `exception/` | 12 | 69 |
| Pruebas | 14 | 1376 |

---

## 2. Matriz de patología del código: olores encontrados y curados

> Diapositiva 2: cuatro familias de olores, cada una con su síntoma y su diagnóstico.

| Familia | Síntoma en Sección Crítica | Dónde | Diagnóstico | Cura aplicada |
|---|---|---|---|---|
| **Bloaters** (código inflado) | Método de 61 líneas que armaba todo el PDF | `ConstanciaService.generar` | Encabezado, datos, tabla y totales en un solo método (violación de SRP) | Extract Method (§7.2). MI de 58 a 82 |
| **Bloaters**: *Primitive Obsession* | Crear una sección exigía 9 valores sueltos | `AdminService` | Datos que viajan juntos sin un tipo propio | Introduce Parameter Object: `NuevaSeccion`, `NuevoCurso`, `NuevoAlumno` (§7.3) |
| **OO Abusers** | Cadena de `if → throw` con las 6 reglas de matrícula | `MatriculaCommandService` | El sistema no delegaba el comportamiento en objetos | **Replace Conditional with Polymorphism**: una clase por regla (§7.4) |
| **OO Abusers** | Cadena de `if` con los requisitos de contraseña | `CuentaService.validar` (McCabe 11) | Comportamiento que debería ser datos | Tabla de reglas `ReglaClave` (§7.1). McCabe de 11 a 7 |
| **Change Preventers**: cirugía de escopeta | Las reglas de matrícula estaban escritas en `MatriculaCommandService` y **copiadas** en `MatriculaService.evaluar` para la oferta | 2 archivos | Cambiar una regla obligaba a tocar dos lugares | La matrícula, la lista de espera y la oferta usan **la misma lista** `ReglasMatricula`. Cada regla vive en un solo archivo |
| **Change Preventers**: conocimiento duplicado | El período "2026-II" escrito en 3 lugares | Constancia, login, panel de administración | Cambiar de período dejaba la constancia desactualizada | Configuración `seccioncritica.periodo` (`a4693e4`) |
| **Couplers**: dependencias innecesarias | `AccesoController` dependía de `MatriculaService` solo para la lista de cuentas demo | `AccesoController` | Fronteras mal definidas | Dependencia eliminada (Remove Dead Code) |
| **Couplers**: *Feature Envy* | La plantilla repetía "hay vacantes y nadie espera" leyendo datos de `Seccion` | `panel.html` | La vista calculaba con datos ajenos | Encapsulate Conditional: `SeccionOferta.abierta()`, `pocasVacantes()` |

A nivel de paquete, los Couplers se previenen con las 5 reglas de arquitectura (§8).

---

## 3. Catálogo de Fowler: refactorizaciones aplicadas

> Diapositiva 3: Extract Method es la cura para los Bloaters, Replace Conditional with Polymorphism para los OO Abusers, e Introduce Parameter Object reduce el acoplamiento.

### 3.1 Las tres fundamentales de la sesión

| Refactorización | Aplicación | Efecto medido |
|---|---|---|
| **Extract Method** | `ConstanciaService.generar` dividido en `encabezado`, `datosDelEstudiante`, `tablaDeCursos`, `filaDeCurso` y `centrada` | MI de 58,3 a 81,9; 61 a 23 líneas |
| | `InicioService.avisos` dividido en `avisosDeLaFila`, `avisoDeLaFila`, `avisosDeEspera` y `cierreMatricula` | McCabe de 11 a 6 |
| | `AdminService.bloque` dividido en `dia` y `validarFranja` | McCabe de 10 a 1 |
| **Replace Conditional with Polymorphism** | Interfaz `ReglaMatricula` con **7 implementaciones**: `CursoNoAprobado`, `UnaSeccionPorCurso`, `CupoDisponible`, `PrerrequisitoAprobado`, `LimiteDeCreditos`, `SinCruceDePracticas` y `DentroDelPlazo` | Complejidad total de `MatriculaCommandService` de **52 a 29**; `MatriculaService.evaluar` de McCabe 7 y MI 77 a McCabe 4 y MI 90; una sola fuente de verdad |
| | Variante con tabla en `CuentaService.REGLAS_CLAVE` | McCabe de 11 a 7 |
| **Introduce Parameter Object** | `Solicitud` (contexto del alumno, curso, sección, sesiones, fila y origen) para las reglas; `NuevaSeccion` (9 campos), `NuevoCurso` y `NuevoAlumno` para el administrador | Las reglas reciben un solo objeto; métodos del administrador con un solo parámetro |

### 3.2 Otras refactorizaciones del catálogo

| Refactorización | Dónde | Olor que resolvió |
|---|---|---|
| Extract Class | `InicioService`, `CalendarioAcademico`, `ConstanciaService`, `ControlIntentos`, `SesionVencida`, `BarridoListaEspera`, `Solicitudes` | Evitar clases que hacen de todo |
| Replace Magic Number with Symbolic Constant | `CUPO_MAXIMO_PERMITIDO`, `PRIMERA_HORA`, `ULTIMA_HORA`, `AVISO_RECIENTE`, `MINUTOS_SEMANA` | Números repetidos |
| Decompose / Encapsulate Conditional | `SeccionOferta.abierta()`, `pocasVacantes()`, `CursoOferta.disponible()`, `EstadoSeccion.titulo()` | Condiciones repetidas en la vista |
| Remove Dead Code | `CuentaDemo`, la lista de cuentas del login y los métodos `verificarReglas*` reemplazados por las reglas | Código sin uso |
| Replace Literal with Configuration | Período académico | Conocimiento duplicado |

---

## 4. Refactorización segura: la red de pruebas

> Diapositiva 5: *"Refactorizar sin cobertura de pruebas automatizadas no es ingeniería, es adivinanza."*

### 4.1 Arnés de pruebas (Test Harness)

Cada refactorización se hizo con el arnés en verde antes y después.

| Clase de prueba | Pruebas | Qué fija |
|---|---|---|
| `MatriculaServiceH2Test` | 18 | Reglas académicas, carreras con hilos, lista de espera, interbloqueo y estado de la oferta, sobre H2 |
| `MatriculaServicePostgresTest` | 18 | **Las mismas 18** contra PostgreSQL 17 real (Testcontainers) |
| `AccesoTest` | 16 | Login, CSRF, activación, bloqueo, cambio y recuperación de contraseña, cookie de sesión vieja |
| `PaginasTest` | 8 | Recorrido de la demo por HTTP; nunca un error 500 |
| `FuncionesTest` | 8 | Lista de espera, historial, constancia PDF, roles, panel de administración |
| `ReglasMatriculaTest` | 6 | **Cada regla por separado, sin base de datos ni Spring**, más la regla de plazo con relojes fijos |
| `InicioServiceTest` | 5 | Página de inicio con fechas fijas |
| `ArquitecturaTest` | 5 | Fronteras entre capas |
| `StranglerFigVerificacionTest` | 4 | Cliente HTTP real contra un **servidor HTTP de verdad** levantado en la prueba; la fachada en fases T1, T2 y T3 |
| `VerificacionAcademicaServiceTest` | 3 | Reintento, timeout y circuit breaker |
| `SeccionTest` | 2 | Invariante de cupos |
| `ServicioExternoCaidoTest` | 1 | Respuesta 503 si cae el servicio externo |

Las reglas convertidas en clases ahora se prueban **sin base de datos**: `ReglasMatriculaTest` construye un `ContextoEstudiante` en memoria. Es una ventaja directa del polimorfismo.

### 4.2 Ciclo Red → Green → Refactor en un caso real

El interbloqueo de la lista de espera (D7) se corrigió con el ciclo completo:

1. **Red.** `elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo` reproduce con dos hilos el cruce peligroso. Con el código anterior **falla en H2 y en PostgreSQL**: el retiro queda esperando más de 3 s.
2. **Green.** El siguiente de la fila se bloquea con `FOR UPDATE SKIP LOCKED` y la prueba pasa.
3. **Refactor.** Se agregaron el barrido periódico (`BarridoListaEspera`) y la regla de no saltarse la fila. El arnés siguió en verde.

### 4.3 Pruebas de caracterización

Una prueba de caracterización fija lo que el sistema **hace hoy**, antes de intervenirlo.

- `laOfertaAnticipaPorQueNoPuedesMatricularte` registró que lo que la oferta muestra (cruce, créditos, sección llena) coincide con lo que la matrícula rechaza. Se escribió **antes** de convertir las reglas en clases y **pasó igual después**: la prueba de que el polimorfismo no cambió el comportamiento.
- `InicioServiceTest` fija las fechas (viernes 27/11/2026 11:00, martes por la noche y enero) para comparar avisos y la próxima clase antes y después de cualquier cambio.

### 4.4 La red en el pipeline

`.github/workflows/ci.yml` ejecuta en cada push a `main` y en cada pull request:

1. Las 94 pruebas, incluidas las de PostgreSQL con Testcontainers.
2. Las 5 reglas de arquitectura.
3. La verificación de cobertura: **falla si las líneas cubiertas bajan de 85 %**.
4. El análisis de SonarCloud con **espera de la puerta de calidad** (§8).

---

## 5. Deuda técnica y métricas de mantenibilidad

> Diapositiva 4: cuadrante de Fowler, McCabe (< 10 sano, 11–20 riesgo, > 20 inmantenible) e Índice de Mantenibilidad (> 85 excelente).

### 5.1 Complejidad ciclomática (McCabe)

Medida con PMD 7.7 (regla `CyclomaticComplexity`) sobre todos los métodos de producción.

| Medición | Al terminar las funciones nuevas | Después de refactorizar |
|---|---|---|
| Métodos medidos | 279 | 317 |
| Sanos (< 10) | 276 | **317 (todos)** |
| En **riesgo** (11–20) | **3** | **0** |
| Inmantenibles (> 20) | 0 | 0 |
| Máximo | 11 | **9** |
| Promedio | 1,72 | **1,69** |

En la v1.0 ningún método llegaba a 10. Las funciones nuevas pusieron tres en la zona de riesgo sin que nadie lo notara, y se detectó **al medir**:

| Método o clase | Antes | Después | Refactorización |
|---|---|---|---|
| `CuentaService.validar` | 11 (riesgo) | 7 | Tabla de reglas |
| `InicioService.avisos` | 11 (riesgo) | 6 | Extract Method |
| `AdminService.bloque` | 10 | 1 | Extract Method |
| `MatriculaService.evaluar` | 7 | 4 | Replace Conditional with Polymorphism |
| `MatriculaCommandService` (complejidad total de la clase) | 52 | **29** | Replace Conditional with Polymorphism |

Cada regla de matrícula tiene ahora una complejidad de 2 a 5. Se entiende y se prueba por separado.

### 5.2 Índice de Mantenibilidad (MI)

El MI combina tres medidas, como indica la diapositiva:

```
MI = 171 − 5,2·ln(Volumen de Halstead) − 0,23·McCabe − 16,2·ln(LOC)
```

**Aclaración de escala.** Hay dos versiones en uso:

| Escala | Fórmula | Umbrales |
|---|---|---|
| **Original** (SEI) | La de arriba | > 85 alto · 65–85 moderado · < 65 bajo |
| **Normalizada 0–100** (la que usa Visual Studio) | `max(0, MI × 100 / 171)` | ≥ 20 bueno · 10–19 moderado · < 10 bajo |

El umbral "> 85 excelente" de la diapositiva corresponde a la escala **original**, y aquí se reportan ambas. Se calcula **por método**, que es como se define la métrica.

| Medición | Antes de refactorizar `generar` | Al cierre |
|---|---|---|
| Métodos medidos | 274 | 309 |
| Promedio (escala original) | 122,7 | **122,4** |
| Promedio (escala 0–100) | 71,8 | **71,6** |
| MI alto (> 85) | 268 | **304** |
| MI moderado (65–85) | 5 | 5 |
| **MI bajo (< 65)** | **1** | **0** |

El único método con MI bajo era `ConstanciaService.generar`: **58,3**, con 61 líneas, pero de complejidad apenas 5. **McCabe no lo detectaba, el MI sí**, porque también pesa el tamaño y el volumen; por eso la sesión pide ambas métricas. Tras Extract Method quedó en 81,9.

Los 5 métodos que quedan en la zona moderada (MI entre 77 y 85) son de orquestación: `asignarDesdeEspera`, `oferta`, `inicio`, la configuración de seguridad y `generar`. Ninguno pasa de McCabe 6.

### 5.3 Registro de deuda técnica (cuadrante de Fowler)

| | Inadvertido | Deliberado |
|---|---|---|
| **Prudente** | "Ahora entendemos cómo debimos haberlo diseñado" | "Debemos lanzar ahora y asumir las consecuencias; lo arreglaremos luego" |
| **Temerario** | "¿Qué es el diseño orientado a objetos?" | "No tenemos tiempo para el diseño, solo programa" |

| ID | Deuda | Cuadrante | Interés (qué cuesta no pagarla) | Estado |
|---|---|---|---|---|
| D1 | `schema.sql` en cada arranque, sin migraciones versionadas | Prudente, deliberado | Con varias instancias todas lo ejecutan a la vez; no hay historial del esquema | Pendiente: Flyway |
| D2 | Datos de demostración también en el perfil `postgres` | Prudente, deliberado | Alumnos ficticios en producción | **Pagada en parte**: la contraseña demo solo existe en el perfil `demo` |
| D3 | Sesión HTTP en memoria | Prudente, deliberado | Con balanceador se pierde la sesión al cambiar de instancia | Pendiente: Spring Session JDBC |
| D4 | Correos solo en el registro | Prudente, deliberado | Fuera del modo demo nadie activa su cuenta | Pendiente: notificador SMTP |
| D5 | Verificador académico solo simulado | Prudente, deliberado | Sin integración real | **Pagada en parte**: cliente HTTP real y fachada de enrutamiento implementados (fase T1, §6); falta la URL del sistema real de la universidad |
| D6 | Reglas de matrícula copiadas en dos clases (cirugía de escopeta) | Prudente, inadvertido | La pantalla podía prometer algo que el servidor rechazara | **Pagada**: `ReglaMatricula` |
| D7 | Interbloqueo posible al asignar desde la lista de espera | Prudente, inadvertido | Un usuario recibía "intenta nuevamente" sin causa | **Pagada** (`1b4be6a`) con Red→Green→Refactor |
| D8 | 3 métodos en riesgo de McCabe | Temerario, deliberado: se priorizó entregar sin medir | Más difíciles de probar y cambiar | **Pagada** (`5b5e52e`) y vigilada por SonarCloud |
| D9 | Período escrito a mano en 3 lugares | Prudente, inadvertido | Constancia desactualizada | **Pagada** (`a4693e4`) |
| D10 | `ConstanciaService.generar` con MI bajo | Prudente, inadvertido | Método largo | **Pagada** (`f2d07a8`) |
| D11 | JavaScript (búsqueda y filtros) sin pruebas automáticas | Prudente, deliberado | El CI no detecta errores de JavaScript | Verificado a mano; pendiente: pruebas de navegador |
| D12 | Formularios del administrador pierden lo escrito al fallar | Prudente, deliberado | Mala experiencia | Pendiente |
| D13 | El calendario académico no impedía matricularse fuera de fechas | Prudente, deliberado | Regla de negocio sin aplicar | **Pagada**: regla `DentroDelPlazo`, activable con `APLICAR_PLAZO_MATRICULA=true` |
| D14 | La evidencia de la v1.0 dice 37 pruebas | Prudente, deliberado | Documentación desactualizada | Este documento la actualiza (94) |

**Balance:** de 14 deudas, **7 pagadas** (D6, D7, D8, D9, D10, D13, D14), **2 pagadas en parte** (D2, D5) y **5 pendientes con plan** (D1, D3, D4, D11, D12). La única temeraria (D8) está pagada, y SonarCloud la vigila para que no vuelva.

**Justificación de la siguiente inversión con métricas.** Lo que queda pendiente no afecta la mantenibilidad del código, que ya está sana en McCabe y en MI, sino la **operación en la nube**: D1, D3 y D4. Por eso la siguiente inversión va a infraestructura (Flyway, sesión compartida y correo), no a más refactorización.

---

## 6. Patrones de refactorización a escala: Strangler Fig

> Diapositiva 6: migración incremental en tres fases, con una fachada de enrutamiento, en lugar de un reemplazo total (Big Bang).

Se aplicó a la **verificación académica**, el borde externo del sistema.

| Pieza | Clase | Papel en el patrón |
|---|---|---|
| Sistema viejo | `VerificadorAcademicoDemo` | Simulado; hoy recibe el tráfico |
| Sistema nuevo | `VerificadorAcademicoHttp` | Cliente del sistema académico real: `GET {url}/estudiantes/{id}/habilitacion` → `{"habilitado": true\|false, "motivo": "…"}` |
| **Fachada de enrutamiento** | `VerificadorEnrutado` | Decide por configuración a cuál de los dos va cada estudiante. Quien verifica (`VerificacionAcademicaService`) no sabe que hay dos |
| Protección | `VerificacionAcademicaService` | Timeout, 3 reintentos y circuit breaker. Un "no habilitado" es una respuesta válida: **no se reintenta ni abre el circuito** |

Las fases se cambian **solo con configuración**, sin recompilar:

| Fase | Configuración | Qué ocurre |
|---|---|---|
| **T1: Fase inicial** (estado actual) | `VERIFICACION_ACADEMICA_PORCENTAJE=0` | El cliente nuevo existe y está probado contra un servidor HTTP real, pero no recibe tráfico |
| **T2: Transición (intercepción)** | `VERIFICACION_ACADEMICA_URL=https://…` y `PORCENTAJE` entre 1 y 99 | La fachada manda ese porcentaje de estudiantes al sistema real. El reparto es estable: el mismo estudiante siempre va al mismo lado. Si el real falla, el circuit breaker protege la matrícula |
| **T3: Fase final** | `PORCENTAJE=100` | Todo el tráfico va al sistema real; el simulado queda para pruebas y demo |

Salvaguardas probadas en `StranglerFigVerificacionTest`:
- Con un porcentaje de 30, exactamente 30 de 100 estudiantes van al nuevo.
- No se puede arrancar en T2 sin URL configurada.
- Un "no habilitado" llega al estudiante con el motivo del sistema académico, sin reintentos.

Al arrancar, la aplicación registra en qué fase está (`evento=strangler_fig_verificacion fase=T1`).

---

## 7. Hacia una arquitectura limpia: demostración con el código del proyecto

> Diapositiva 8: diagnóstico (código con olores) y luego intervención, con el código del proyecto en lugar de Python.

### 7.1 OO Abuser: cadena de `if` reemplazada por una tabla de reglas

**Diagnóstico** (`CuentaService.validar`, McCabe 11, zona de riesgo):

```java
if (clave == null || clave.length() < 8) throw new ClaveInvalidaException("…al menos 8 caracteres.");
if (clave.getBytes(UTF_8).length > 72)  throw new ClaveInvalidaException("…demasiado larga…");
if (clave.chars().noneMatch(Character::isLetter) || clave.chars().noneMatch(Character::isDigit))
    throw new ClaveInvalidaException("…combinar letras y números.");
if (!clave.equals(confirmacion)) throw new ClaveInvalidaException("Las contraseñas no coinciden.");
```

**Intervención** (McCabe 7): los requisitos pasan a ser datos y el método solo los recorre.

```java
private record ReglaClave(Predicate<String> incumple, String mensaje) { }

private static final List<ReglaClave> REGLAS_CLAVE = List.of(
        new ReglaClave(c -> c.length() < 8, "La contraseña debe tener al menos 8 caracteres."),
        new ReglaClave(c -> c.getBytes(UTF_8).length > 72, "La contraseña es demasiado larga (máximo 72 caracteres)."),
        new ReglaClave(c -> c.chars().noneMatch(Character::isLetter), "La contraseña debe combinar letras y números."),
        new ReglaClave(c -> c.chars().noneMatch(Character::isDigit), "La contraseña debe combinar letras y números."));

for (var regla : REGLAS_CLAVE)
    if (regla.incumple().test(texto)) throw new ClaveInvalidaException(regla.mensaje());
```

### 7.2 Bloater: método largo dividido con Extract Method

**Diagnóstico** (`ConstanciaService.generar`: 61 líneas, MI 58,3, bajo): un solo método abría el PDF, escribía el encabezado, armaba la tabla de datos, recorría los cursos, calculaba totales y cerraba el documento.

**Intervención** (23 líneas, MI 81,9): el método principal se lee como un índice.

```java
documento.open();
encabezado(documento);
documento.add(datosDelEstudiante(estudiante, creditos));
documento.add(tablaDeCursos(inscripciones, horarios, creditos));
documento.add(espaciado(new Paragraph("Esta constancia refleja…"), 28, 0));
documento.close();
```

### 7.3 Primitive Obsession: Introduce Parameter Object

Es el mismo caso que el `OrdenPayload` de la diapositiva.

**Diagnóstico:** crear una sección exige 9 valores. Como parámetros sueltos, la firma habría sido:

```java
crearSeccion(Long cursoId, String nombre, Integer cupo, Integer teoriaDia, String teoriaInicio,
             String teoriaFin, Integer practicaDia, String practicaInicio, String practicaFin)
```

**Intervención:** un record los agrupa y Spring lo llena desde el formulario. La validación quedó extraída en `bloque`, `dia`, `minutos` y `validarFranja`, que es el paso 2 (Extract Method) de la diapositiva.

```java
public record NuevaSeccion(Long cursoId, String nombre, Integer cupo,
                           Integer teoriaDia, String teoriaInicio, String teoriaFin,
                           Integer practicaDia, String practicaInicio, String practicaFin) { }

@PostMapping("/secciones")
public String crearSeccion(@ModelAttribute NuevaSeccion seccion, RedirectAttributes flash) { … }
```

### 7.4 OO Abuser y cirugía de escopeta: Replace Conditional with Polymorphism

**Diagnóstico.** Las reglas de matrícula eran una cadena de `if → throw` en `MatriculaCommandService`. Además estaban **copiadas** en `MatriculaService.evaluar` para que la oferta anticipara el resultado:

```java
// MatriculaCommandService (complejidad total de la clase: 52)
if (estudiantes.aprobo(id, curso.id()))                 throw new MatriculaRechazadaException("Ya aprobaste…");
if (matriculas.matriculadoEnCurso(id, curso.id()))       throw new MatriculaRechazadaException("Ya estás matriculado…");
if (seccion.agotada())                                   throw new CupoNoDisponibleException();
if (curso.tienePrerrequisito() && !estudiantes.aprobo(id, curso.prerrequisito())) throw new PrerrequisitoNoCumplidoException();
if (matriculas.creditos(id) + curso.creditos() > estudiante.maxCreditos())        throw new CreditosExcedidosException();
validarHorario(curso, secciones.sesiones(seccionId), matriculas.agenda(id));
// … y en MatriculaService.evaluar, las mismas condiciones otra vez, para la pantalla.
```

**Intervención.** Una interfaz con una clase por regla, y una lista que usan la matrícula, la lista de espera y la oferta:

```java
public interface ReglaMatricula {
    Optional<Impedimento> evaluar(Solicitud solicitud);   // Solicitud = Parameter Object
}

class LimiteDeCreditos implements ReglaMatricula {
    public Optional<Impedimento> evaluar(Solicitud s) {
        int libres = s.contexto().creditosLibres();
        if (s.curso().creditos() <= libres) return Optional.empty();
        return Optional.of(new Impedimento(EstadoSeccion.EXCEDE_CREDITOS,
                "Necesitas " + s.curso().creditos() + " créditos y te quedan " + libres + ".",
                new CreditosExcedidosException()));
    }
}

// La matrícula:   reglas.exigir(solicitud);            → lanza el primer impedimento
// La oferta:      reglas.paraLaOferta(solicitud);      → muestra estado y motivo
```

**Resultado:**
- La complejidad total de `MatriculaCommandService` bajó de 52 a 29.
- `evaluar` pasó de McCabe 7 a 4.
- Cada regla se prueba sola, sin base de datos.
- Agregar una regla es crear una clase: `DentroDelPlazo` se sumó así y pagó la deuda D13 sin tocar a nadie.

---

## 8. Análisis estático y refactorización automatizada

> Diapositiva 7: tres estaciones. El quirófano (IDE), el análisis estructural (linters y AST) y la integración continua (SonarQube con Quality Gates).

| Estación | En el proyecto |
|---|---|
| **Quirófano (IDE local)** | Las refactorizaciones automáticas del IDE (renombrar, extraer métodos, mover clases), con el compilador y las 94 pruebas confirmando cada paso |
| **Análisis estructural (linters y AST)** | **PMD** recorre el árbol de sintaxis (AST) y mide McCabe. **ArchUnit** analiza el bytecode y verifica las 5 reglas de capas. `metricas/mantenibilidad.py` calcula el MI por método |
| **Integración continua (Quality Gates)** | **GitHub Actions** bloquea el pipeline si falla una prueba o una regla de arquitectura, o si la cobertura baja de 85 %. **SonarCloud** analiza en cada push y, con `sonar.qualitygate.wait=true`, **hace fallar el pipeline si el código nuevo no pasa la puerta de calidad** |

Hallazgos del análisis estático:

| Hallazgo | Herramienta | Decisión |
|---|---|---|
| Parámetro `error` sin usar en `VerificacionAcademicaService.rechazar` | PMD | **Defecto real**: el registro perdía la causa de la falla. Corregido (`5b5e52e`) |
| Paréntesis innecesarios en `InicioService.minutosHasta` | PMD | Se aceptan: hacen explícita la precedencia |
| 3 métodos en zona de riesgo de McCabe | PMD | Refactorizados (§5.1) |
| 1 método con MI bajo | `mantenibilidad.py` | Refactorizado (§5.2) |

**Puerta de calidad de SonarCloud** (sobre el código nuevo):

| Condición | Umbral |
|---|---|
| Cobertura | ≥ 85 % |
| Líneas duplicadas | < 3 % |
| Calificación de mantenibilidad, confiabilidad y seguridad | A |
| Puntos sensibles de seguridad revisados | 100 % |

**Configuración en el repositorio:** el `pom.xml` define `sonar.organization`, `sonar.projectKey` y el reporte de JaCoCo, y `ci.yml` tiene el paso del análisis. Para activarlo con la cuenta de GitHub del repositorio:

1. Iniciar sesión en sonarcloud.io con GitHub e importar `SuazoDino/SeccionCritica`.
2. En *Administration → Analysis Method*, desactivar *Automatic Analysis*, porque el análisis lo hace el CI.
3. Generar un token y guardarlo en GitHub: *Settings → Secrets and variables → Actions → New repository secret*, con el nombre `SONAR_TOKEN`.
4. Si SonarCloud asigna otra organización o clave de proyecto, ajustar `sonar.organization` y `sonar.projectKey` en el `pom.xml`.

Mientras no exista el secreto, el paso se omite y el resto del pipeline funciona igual.

---

## 9. Síntesis de calidad: el decálogo aplicado y los próximos pasos

> Diapositiva 9: higiene continua, seguridad primero y decisiones con métricas.

| Principio | Cómo se aplicó |
|---|---|
| **Higiene continua (regla del Boy Scout)** | La duplicación del período y el parámetro que PMD encontró sin usar se corrigieron al pasar por el código, sin abrir una tarea aparte. Cada función nueva se midió y se limpió antes de cerrar la versión |
| **Seguridad primero** | Ninguna refactorización sin el arnés en verde antes y después. La de mayor riesgo, las reglas de matrícula, se hizo con una prueba de caracterización escrita antes. El interbloqueo se corrigió con una prueba que primero falló |
| **Decisiones con métricas** | McCabe detectó 3 métodos en riesgo, el MI encontró un método largo que McCabe no veía, y la complejidad total de la clase justificó y midió `ReglaMatricula` (52 → 29). Con el código ya sano, las métricas dirigen la siguiente inversión hacia la infraestructura |

Próximos pasos:

| Prioridad | Tarea | Deuda que paga |
|---|---|---|
| 1 | Activar SonarCloud (los 4 pasos del §8) y marcar el check de CI como obligatorio en `main` | Vigilancia de D8 y D10 |
| 2 | Flyway, separar los datos demo y agregar un `Dockerfile` | D1, D2 |
| 3 | Spring Session JDBC y notificador SMTP | D3, D4 |
| 4 | Pasar la verificación académica a la fase T2 cuando la universidad entregue la URL del sistema real | D5 |
| 5 | Pruebas de navegador para el JavaScript y conservar los formularios del administrador | D11, D12 |

**Hacia la Semana 13** (mantenimiento según ISO/IEC 14764 y análisis de impacto del cambio). El proyecto ya tiene la base para analizar el impacto de un cambio:
- Las reglas de arquitectura dicen qué capas puede tocar un cambio.
- Cada regla de negocio vive en un solo archivo.
- El registro de deuda dice dónde está el riesgo.
- El arnés de pruebas dice si el comportamiento cambió.

---

## 10. Cómo reproducir las cifras

Desde `Prototipo/`:

```bash
# 94 pruebas, reglas de arquitectura y umbral de cobertura (Docker para la parte de PostgreSQL)
./mvnw clean verify
# Reporte de cobertura: target/site/jacoco/index.html

# Complejidad ciclomática de todos los métodos (PMD) e Índice de Mantenibilidad por método
./mvnw -f metricas/pom.xml pmd:pmd
python3 metricas/mantenibilidad.py metricas/target/pmd.xml
TOP=20 python3 metricas/mantenibilidad.py metricas/target/pmd.xml   # los 20 métodos con el MI más bajo

# Análisis de SonarCloud desde la máquina local (requiere el token)
SONAR_TOKEN=… ./mvnw verify sonar:sonar
```

| Archivo | Qué hace |
|---|---|
| `metricas/mccabe.xml` | Regla `CyclomaticComplexity` con umbral 1, para que PMD liste todos los métodos |
| `metricas/pom.xml` | Proyecto auxiliar que ejecuta PMD sobre `src/main/java`; no forma parte de la build |
| `metricas/mantenibilidad.py` | Volumen de Halstead y MI por método en las dos escalas; solo usa la biblioteca estándar de Python |

Variables de entorno introducidas en esta versión:

| Variable | Uso | Valor por omisión |
|---|---|---|
| `APLICAR_PLAZO_MATRICULA` | Activa la regla `DentroDelPlazo` | `false` |
| `VERIFICACION_ACADEMICA_URL` | URL del sistema académico real | vacía |
| `VERIFICACION_ACADEMICA_PORCENTAJE` | Fase del Strangler Fig (0 = T1, 1–99 = T2, 100 = T3) | `0` |
| `SONAR_TOKEN` (secreto de GitHub) | Activa el análisis de SonarCloud en el CI | — |

Historial de la v1.1:

```bash
git log --oneline 782efa6..HEAD
```
