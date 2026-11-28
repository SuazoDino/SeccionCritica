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

Parte de la v1.0 entregada en el parcial y llega a la **v1.1** actual. Todas las cifras están medidas sobre el código del repositorio; el §10 explica cómo reproducirlas.

## Resumen

| Indicador | v1.0 (parcial) | v1.1 (actual) | Meta de la sesión |
|---|---|---|---|
| Pruebas automatizadas | 37 | **84** (0 fallos) | Arnés de pruebas antes de refactorizar |
| Cobertura de líneas (JaCoCo) | no medida | **94,7 %** | — (umbral del proyecto: 85 %) |
| Cobertura de ramas | no medida | **77,6 %** | — |
| Complejidad ciclomática máxima por método | menor que 10 | **9** | < 10 = sano |
| Métodos en zona de riesgo de McCabe (11–20) | 0 | **0** (llegaron a 3 y se refactorizaron) | 0 |
| Índice de Mantenibilidad promedio por método | no medido | **122,4** en la escala original (71,6 de 100) | > 85 = excelente |
| Métodos con MI bajo (< 65) | no medido | **0** (había 1 y se refactorizó) | 0 |
| Reglas de arquitectura automatizadas | 0 | **5** (ArchUnit) | Fronteras explícitas |
| Integración continua | no | **GitHub Actions** en cada push y pull request | Bloqueo automático en el pipeline |

---

## 1. Contexto: qué cambió desde la v1.0

La v1.0 era un monolito web en capas (`controller → service → repository → model`) con matrícula concurrente y control de cupos mediante `SELECT … FOR UPDATE`. La v1.1 agrega funciones sobre esa misma arquitectura.

| Área | Funciones nuevas | Commits |
|---|---|---|
| Acceso | Activación de cuenta en el primer acceso, bloqueo tras 5 intentos fallidos, sesión de 30 minutos, cookie "recordarme" con clave configurable | `b93e79a`, `b540f70` |
| Matrícula | Lista de espera con asignación automática, historial de movimientos, constancia en PDF | `4e7f1ff`, `1b4be6a` |
| Administración | Panel con rol `ADMIN`: ocupación de cupos, cambio de cupo, cursos, secciones y alumnos | `4e7f1ff` |
| Interfaz | Oferta que anticipa por qué no puedes tomar una sección, portal del estudiante (Inicio, Mi perfil), logo | `748266a`, `82de908`, `dd7d920` |
| Calidad | CI, cobertura, reglas de arquitectura y refactorizaciones medidas | `2ccf669`, `5b5e52e`, `a4693e4` y el commit de este documento |

| Capa | Archivos | Líneas (sin líneas en blanco) |
|---|---|---|
| `controller/` | 6 | 431 |
| `service/` | 13 | 1137 |
| `repository/` | 8 | 466 |
| `model/` | 24 | 264 |
| `seguridad/` | 7 | 242 |
| `exception/` | 11 | 60 |
| Plantillas HTML | 9 | 895 |
| Pruebas | 12 | 1164 |

Las pruebas tienen casi tantas líneas como toda la capa de servicio. Esa es la red que permitió refactorizar con seguridad (§4).

---

## 2. Matriz de patología del código: olores encontrados en el proyecto

> Diapositiva 2: cuatro familias de olores, cada una con su síntoma y su diagnóstico.

| Familia | Síntoma en Sección Crítica | Dónde | Diagnóstico | Cura aplicada |
|---|---|---|---|---|
| **Bloaters** (código inflado) | Método de 61 líneas que armaba todo el PDF | `ConstanciaService.generar` | Acumulaba encabezado, datos, tabla de cursos y totales (violación de SRP) | Extract Method (§7.2). MI de 58 a 82 |
| **Bloaters**: *Primitive Obsession* y lista larga de parámetros | Crear una sección exigía curso, nombre, cupo, día, inicio y fin de teoría, y día, inicio y fin de práctica: 9 valores sueltos | `AdminService` | Datos que viajan juntos sin un tipo propio | Introduce Parameter Object: `NuevaSeccion`, `NuevoCurso`, `NuevoAlumno` |
| **OO Abusers** | Cadenas de `if` que crecían con cada requisito de contraseña | `CuentaService.validar` (McCabe 11) | Comportamiento que debería ser datos o polimorfismo | Tabla de reglas `ReglaClave` (§7.1). McCabe de 11 a 7 |
| **OO Abusers** | Cadena de `if → throw` con las reglas de matrícula | `MatriculaCommandService` | Cada regla nueva alarga la cadena | Se dividió con Extract Method. **Pendiente:** Replace Conditional with Polymorphism con `ReglaMatricula` (deuda D6) |
| **Change Preventers**: cirugía de escopeta | Las reglas de matrícula viven en `MatriculaCommandService` y se repiten en `MatriculaService.evaluar` para anticiparlas en la oferta | 2 archivos | Cambiar una regla exige tocar dos lugares | Mitigado con una prueba que compara ambos (§4). Cura definitiva: `ReglaMatricula` compartida |
| **Change Preventers**: conocimiento duplicado | El período "2026-II" estaba escrito en 3 lugares (constancia, login, panel de administración) | 3 archivos | Cambiar de período dejaba la constancia desactualizada | Se reemplazó por la configuración `seccioncritica.periodo` (`a4693e4`) |
| **Couplers**: dependencias innecesarias | `AccesoController` dependía de `MatriculaService` solo para la lista de cuentas demo | `AccesoController` | Fronteras mal definidas entre acceso y matrícula | Se eliminó la dependencia (Remove Dead Code) |
| **Couplers**: *Feature Envy* evitado | La plantilla repetía "hay vacantes y nadie espera" leyendo datos de `Seccion` | `panel.html` | La vista calculaba con datos de otro objeto | Encapsulate Conditional: `SeccionOferta.abierta()`, `pocasVacantes()` |

Las fronteras entre capas se protegen con pruebas de arquitectura (§6.2), que evitan los Couplers a nivel de paquete.

---

## 3. Catálogo de Fowler: refactorizaciones aplicadas

> Diapositiva 3: Extract Method es la cura para los Bloaters, Replace Conditional with Polymorphism para los OO Abusers, e Introduce Parameter Object reduce el acoplamiento.

### 3.1 Las tres fundamentales de la sesión

| Refactorización | Aplicación | Efecto medido |
|---|---|---|
| **Extract Method** | `ConstanciaService.generar` dividido en `encabezado`, `datosDelEstudiante`, `tablaDeCursos`, `filaDeCurso` y `centrada` | MI de 58,3 a 81,9; 61 a 23 líneas |
| | `InicioService.avisos` dividido en `avisosDeLaFila`, `avisoDeLaFila`, `avisosDeEspera` y `cierreMatricula` | McCabe de 11 a 6 |
| | `AdminService.bloque` dividido en `dia` y `validarFranja` | McCabe de 10 a 1 |
| | `MatriculaCommandService.verificarReglas` dividido en `verificarNoCursado` y `verificarReglasAcademicas` | Permitió que la lista de espera reutilice las reglas **sin** la de cupo, sin duplicarlas |
| **Replace Conditional with Polymorphism** | Variante con tabla: `CuentaService.REGLAS_CLAVE`, una lista de `ReglaClave(predicado, mensaje)` que se recorre | McCabe de 11 a 7; agregar un requisito ya no sube la complejidad |
| | **Pendiente:** `ReglaMatricula` (§5) | — |
| **Introduce Parameter Object** | `NuevaSeccion` (9 campos), `NuevoCurso` (4) y `NuevoAlumno` (6), que Spring llena desde el formulario | Métodos de `AdminService` con un solo parámetro |

### 3.2 Otras refactorizaciones del catálogo usadas

| Refactorización | Dónde | Olor que resolvió |
|---|---|---|
| Extract Class | `InicioService`, `CalendarioAcademico`, `ConstanciaService`, `ControlIntentos`, `SesionVencida`, `BarridoListaEspera` | Evitar que `MatriculaService` y `SeguridadConfig` se volvieran clases que hacen de todo |
| Replace Magic Number with Symbolic Constant | `CUPO_MAXIMO_PERMITIDO`, `PRIMERA_HORA`, `ULTIMA_HORA`, `AVISO_RECIENTE`, `MINUTOS_SEMANA` | Números repetidos entre validaciones |
| Decompose / Encapsulate Conditional | `SeccionOferta.abierta()`, `pocasVacantes()`, `CursoOferta.disponible()` | Condiciones repetidas en la vista |
| Remove Dead Code | `CuentaDemo` y la lista de cuentas del login | Código sin uso al quitar la tarjeta de demostración |
| Replace Literal with Configuration | El período en 3 lugares → `seccioncritica.periodo` | Conocimiento duplicado |

---

## 4. Refactorización segura: la red de pruebas

> Diapositiva 5: *"Refactorizar sin cobertura de pruebas automatizadas no es ingeniería, es adivinanza."*

### 4.1 Arnés de pruebas (Test Harness)

Antes de cada refactorización se ejecutó el arnés completo, y se volvió a ejecutar después. Las 84 pruebas pasaron en ambos casos.

| Clase de prueba | Pruebas | Qué fija |
|---|---|---|
| `MatriculaServiceH2Test` | 18 | Reglas académicas, carreras con hilos, lista de espera, interbloqueo y estado de la oferta, sobre H2 |
| `MatriculaServicePostgresTest` | 18 | **Las mismas 18** contra PostgreSQL 17 real (Testcontainers) |
| `AccesoTest` | 16 | Login, CSRF, activación, bloqueo por intentos, cambio y recuperación de contraseña, cookie de sesión vieja |
| `PaginasTest` | 8 | Recorrido de la demo por HTTP; enlaces mal formados nunca dan error 500 |
| `FuncionesTest` | 8 | Lista de espera, historial, constancia PDF, separación de roles, panel de administración |
| `InicioServiceTest` | 5 | Página de inicio con **fechas fijas** (no depende del día en que se ejecute) |
| `ArquitecturaTest` | 5 | Fronteras entre capas |
| `VerificacionAcademicaServiceTest` | 3 | Reintento, timeout y circuit breaker |
| `SeccionTest` | 2 | Invariante de cupos |
| `ServicioExternoCaidoTest` | 1 | Respuesta 503 cuando cae el servicio externo |

`ReglasMatriculaTestBase` define las pruebas una vez y dos subclases las ejecutan contra H2 y contra PostgreSQL. Así se garantiza que las reglas no dependen del motor de base de datos.

### 4.2 Ciclo Red → Green → Refactor en un caso real

El interbloqueo de la lista de espera (deuda D7) se corrigió siguiendo el ciclo completo:

1. **Red.** `elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo` reproduce con dos hilos el cruce peligroso. Con el código anterior **falla en H2 y en PostgreSQL**: el retiro queda esperando más de 3 s.
2. **Green.** El siguiente de la fila se bloquea con `FOR UPDATE SKIP LOCKED` y la prueba pasa.
3. **Refactor.** La vacante reservada se asigna con un barrido periódico (`BarridoListaEspera`), y se agregó la regla de no saltarse la fila. El arnés completo siguió en verde.

### 4.3 Pruebas de caracterización

Una prueba de caracterización fija lo que el sistema **hace hoy**, antes de intervenirlo. Se usaron dos:

- `laOfertaAnticipaPorQueNoPuedesMatricularte` registra que lo que la oferta muestra (cruce, créditos, sección llena) coincide con lo que la matrícula rechaza. Congela ese comportamiento antes de unificar las reglas en `ReglaMatricula`.
- `InicioServiceTest` fija las fechas (viernes 27/11/2026 11:00, martes por la noche, enero) para que los avisos y la próxima clase se puedan comparar antes y después de cualquier cambio.

### 4.4 La red en el pipeline

`.github/workflows/ci.yml` ejecuta `mvnw verify` en cada push a `main` y en cada pull request:

- Corre las 84 pruebas, incluidas las de PostgreSQL con Testcontainers.
- Corre las 5 reglas de arquitectura.
- **Falla si la cobertura de líneas baja de 85 %** (propiedad `cobertura.minima` del `pom.xml`).
- Publica el reporte de JaCoCo.

---

## 5. Deuda técnica y métricas de mantenibilidad

> Diapositiva 4: cuadrante de Fowler, McCabe (< 10 sano, 11–20 riesgo, > 20 inmantenible) e Índice de Mantenibilidad (> 85 excelente).

### 5.1 Complejidad ciclomática (McCabe)

Se midió con PMD 7.7 (regla `CyclomaticComplexity`) sobre los métodos de producción.

| Medición | Al terminar las funciones nuevas | Después de refactorizar |
|---|---|---|
| Métodos sanos (< 10) | 276 de 279 | **290 de 290** |
| Métodos en **riesgo** (11–20) | **3** | **0** |
| Métodos inmantenibles (> 20) | 0 | 0 |
| Máximo | 11 | **9** |
| Promedio | 1,72 | **1,67** |

En la v1.0 ningún método llegaba a 10. Las funciones nuevas metieron tres en la zona de riesgo sin que nadie lo notara, y se detectó **al medir**:

| Método | Antes | Después | Refactorización |
|---|---|---|---|
| `CuentaService.validar` | 11 (riesgo) | 7 | Tabla de reglas |
| `InicioService.avisos` | 11 (riesgo) | 6 | Extract Method |
| `AdminService.bloque` | 10 | 1 | Extract Method |

Métodos sanos que conviene vigilar, con complejidad entre 7 y 9:

| Método | McCabe | Motivo |
|---|---|---|
| `AdminService.crearAlumno` | 9 | Valida 6 campos del formulario |
| `AdminService.crearSeccion` | 8 | Valida curso, nombre, cupo y dos franjas |
| `MatriculaService.evaluar` | 7 | Anticipa las reglas de matrícula en la oferta (deuda D6) |
| `CuentaService.validar` / `cambiarClave` | 7 | Contraseña |
| `Movimiento.etiqueta` | 7 | `switch` de 6 casos (es un mapeo, aceptable) |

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

El umbral "> 85 excelente" de la diapositiva corresponde a la escala **original**. Aquí se reportan ambas.

Se calculó **por método**, que es como se define la métrica. Calculada sobre archivos completos, castiga cualquier clase con muchos métodos pequeños.

| Medición | Antes de refactorizar `generar` | Después |
|---|---|---|
| Promedio (escala original) | 122,7 | **122,4** |
| Promedio (escala 0–100) | 71,8 | **71,6** |
| Métodos con MI alto (> 85) | 268 | **276** |
| Métodos con MI moderado (65–85) | 5 | 7 |
| Métodos con **MI bajo (< 65)** | **1** | **0** |

El único método con MI bajo era `ConstanciaService.generar`: **58,3**, con 61 líneas, pero de complejidad apenas 5. **McCabe no lo detectaba, el MI sí**, porque también pesa el tamaño y el volumen. Por eso la sesión pide usar ambas métricas. Tras el Extract Method: MI **81,9**, 23 líneas, McCabe 3. El promedio bajó un poco porque el método se dividió en cinco, y algunos de los nuevos están en la zona moderada.

### 5.3 Registro de deuda técnica (cuadrante de Fowler)

| | Inadvertido | Deliberado |
|---|---|---|
| **Prudente** | "Ahora entendemos cómo debimos haberlo diseñado" | "Debemos lanzar ahora y asumir las consecuencias; lo arreglaremos luego" |
| **Temerario** | "¿Qué es el diseño orientado a objetos?" | "No tenemos tiempo para el diseño, solo programa" |

| ID | Deuda | Cuadrante | Interés (qué cuesta no pagarla) | Estado |
|---|---|---|---|---|
| D1 | `schema.sql` en cada arranque, con `ALTER … IF NOT EXISTS` acumulados, sin migraciones versionadas | Prudente, deliberado | Con varias instancias todas lo ejecutan a la vez; no hay historial del esquema | Pendiente: Flyway |
| D2 | Datos de demostración (alumnos y cursos) también en el perfil `postgres` | Prudente, deliberado | Aparecerían alumnos ficticios en producción | **Pagada en parte**: la contraseña demo solo existe en el perfil `demo` |
| D3 | Sesión HTTP en memoria | Prudente, deliberado | Con balanceador, el usuario pierde la sesión al cambiar de instancia | Pendiente: Spring Session JDBC |
| D4 | Correos solo en el registro | Prudente, deliberado | Fuera del modo demo nadie puede activar su cuenta | Pendiente: notificador SMTP |
| D5 | Verificador académico simulado | Prudente, deliberado | Sin integración real | Plan Strangler Fig (§6) |
| D6 | Reglas de matrícula repetidas en `MatriculaCommandService` y `MatriculaService.evaluar` (cirugía de escopeta) | Prudente, inadvertido (apareció al rediseñar la oferta) | La pantalla podría prometer algo que el servidor rechaza | Mitigada con prueba de caracterización; cura: `ReglaMatricula` |
| D7 | Interbloqueo posible al asignar desde la lista de espera | Prudente, inadvertido | Un usuario recibía "intenta nuevamente" sin causa | **Pagada** (`1b4be6a`) con el ciclo Red→Green→Refactor (§4.2) |
| D8 | 3 métodos en riesgo de McCabe (≥ 10) | Temerario, deliberado: se priorizó entregar sin medir | Métodos más difíciles de probar y cambiar | **Pagada** (`5b5e52e`) |
| D9 | Período escrito a mano en 3 lugares | Prudente, inadvertido | Constancia desactualizada al cambiar de período | **Pagada** (`a4693e4`) |
| D10 | `ConstanciaService.generar` con MI bajo (58) | Prudente, inadvertido | Método largo, difícil de cambiar | **Pagada** (commit de este documento) |
| D11 | JavaScript (búsqueda, filtros) sin pruebas automáticas | Prudente, deliberado | El CI no detecta errores de JavaScript | Verificado a mano con Node; plan: pruebas de navegador |
| D12 | Formularios del administrador pierden lo escrito al fallar la validación | Prudente, deliberado | Mala experiencia al registrar datos | Pendiente |
| D13 | El calendario académico informa, pero no impide matricularse fuera de fechas | Prudente, deliberado | La regla de fechas no se aplica | Pendiente: una `ReglaMatricula` más |
| D14 | La evidencia de la v1.0 dice 37 pruebas; hoy son 84 | Prudente, deliberado | Documentación desactualizada | Se conserva como registro histórico; este documento la actualiza |

**Balance:** 14 deudas registradas. Están **pagadas** D7, D8, D9 y D10, más parte de D2; **mitigada** D6; y el resto **pendientes con plan**. La única temeraria (D8) ya está pagada.

**Justificación de la siguiente inversión,** usando las métricas como pide el decálogo: `ReglaMatricula` paga D6 y D13. Además baja `MatriculaService.evaluar` (McCabe 7, MI 77, el MI más bajo que queda) y elimina la cirugía de escopeta en la regla de negocio más importante del sistema.

---

## 6. Patrones de refactorización a escala: Strangler Fig

> Diapositiva 6: migración incremental en tres fases, con una fachada de enrutamiento, en lugar de un reemplazo total (Big Bang).

El proyecto ya tiene sus **fachadas de enrutamiento**: interfaces cuya implementación se elige por configuración, sin tocar a quien las usa.

| Fachada | Implementación actual (lo viejo) | Implementación nueva (lo que la rodea) |
|---|---|---|
| `VerificadorAcademico` | `VerificadorAcademicoDemo` (simulado) | Cliente HTTP al sistema académico real |
| `Notificador` | `NotificadorRegistro` (solo registra) | `NotificadorCorreo` con SMTP |
| Rutas web | Páginas Thymeleaf | API REST `/api/v1` que reutiliza los mismos servicios |

Plan por fases para la verificación académica, el caso de mayor riesgo:

| Fase | Qué ocurre | Respaldo que ya existe |
|---|---|---|
| **T1: Fase inicial** | Se crea el cliente HTTP real junto al simulado. Una propiedad `verificacion.proveedor=demo\|real` elige cuál se usa. El tráfico sigue en `demo` | Interfaz `VerificadorAcademico`; pruebas de resiliencia |
| **T2: Transición (intercepción)** | Se activa `real` para un grupo de alumnos o un ambiente. El circuit breaker y el timeout protegen la matrícula si el servicio real falla | `VerificacionAcademicaService`: timeout, 3 reintentos y circuit breaker, ya probados |
| **T3: Fase final** | Todo el tráfico va a `real`; el simulado queda solo para pruebas y demo | `ServicioExternoCaidoTest` sigue validando el 503 |

La misma estrategia aplica a `ReglaMatricula`. Primero las reglas nuevas conviven con la cadena de `if` actual, con la prueba de caracterización comparando ambas. Después la oferta y la matrícula pasan a usar la lista común. Al final se retira la cadena.

---

## 7. Hacia una arquitectura limpia: demostración con el código del proyecto

> Diapositiva 8: diagnóstico (código con olores) y luego intervención (Introduce Parameter Object + Extract Method), con el código del proyecto en lugar de Python.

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

private static void validar(String clave, String confirmacion) {
    var texto = clave == null ? "" : clave;
    for (var regla : REGLAS_CLAVE)
        if (regla.incumple().test(texto)) throw new ClaveInvalidaException(regla.mensaje());
    if (!texto.equals(confirmacion)) throw new ClaveInvalidaException("Las contraseñas no coinciden.");
}
```

### 7.2 Bloater: método largo dividido con Extract Method

**Diagnóstico** (`ConstanciaService.generar`: 61 líneas, MI 58,3, bajo): un solo método abría el PDF, escribía el encabezado, armaba la tabla de datos, recorría los cursos con sus celdas, calculaba totales y cerraba el documento.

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

Es el mismo caso que el ejemplo de la diapositiva (`OrdenPayload`), aplicado a la creación de secciones.

**Diagnóstico:** crear una sección exige 9 valores. Como parámetros sueltos, la firma habría sido:

```java
crearSeccion(Long cursoId, String nombre, Integer cupo, Integer teoriaDia, String teoriaInicio,
             String teoriaFin, Integer practicaDia, String practicaInicio, String practicaFin)
```

**Intervención:** un record los agrupa y Spring lo llena directo desde el formulario.

```java
public record NuevaSeccion(Long cursoId, String nombre, Integer cupo,
                           Integer teoriaDia, String teoriaInicio, String teoriaFin,
                           Integer practicaDia, String practicaInicio, String practicaFin) { }

@PostMapping("/secciones")
public String crearSeccion(@ModelAttribute NuevaSeccion seccion, RedirectAttributes flash) { … }
```

La validación quedó extraída en `bloque`, `dia`, `minutos` y `validarFranja`, como el paso 2 (Extract Method) de la diapositiva.

---

## 8. Análisis estático y refactorización automatizada

> Diapositiva 7: tres estaciones. El quirófano (IDE), el análisis estructural (linters y AST) y la integración continua (SonarQube con Quality Gates).

| Estación | En el proyecto | Estado |
|---|---|---|
| **Quirófano (IDE local)** | Renombrar, extraer métodos y mover clases con las refactorizaciones automáticas del IDE. El compilador y las 84 pruebas confirman cada paso | En uso |
| **Análisis estructural (linters y AST)** | **PMD** analiza el árbol de sintaxis (AST) y mide la complejidad. **ArchUnit** analiza el bytecode y verifica las capas. El script `mantenibilidad.py` calcula el MI | En uso (§10) |
| **Integración continua (Quality Gates)** | **GitHub Actions** bloquea el pipeline si falla una prueba o una regla de arquitectura, o si la cobertura baja de 85 % | En uso |
| | **SonarCloud** para duplicación, seguimiento histórico de la mantenibilidad y puerta de calidad sobre el código nuevo | Pendiente (§9) |

Hallazgos del análisis estático con las reglas por defecto de PMD:

| Hallazgo | Decisión |
|---|---|
| `VerificacionAcademicaService.rechazar`: parámetro `error` sin usar | **Defecto real**: el registro perdía la causa de la falla del servicio externo. Corregido (`5b5e52e`) |
| `InicioService.minutosHasta`: paréntesis innecesarios | Se aceptan: hacen explícita la precedencia en un cálculo modular |

Puerta de calidad propuesta para SonarCloud, alineada con las métricas de la sesión:

| Condición sobre el código nuevo | Umbral |
|---|---|
| Cobertura | ≥ 85 % |
| Complejidad ciclomática por método | < 10 (zona sana) |
| Líneas duplicadas | < 3 % |
| Defectos y vulnerabilidades nuevos | 0 |
| Calificación de mantenibilidad | A |

---

## 9. Síntesis de calidad: el decálogo aplicado y los próximos pasos

> Diapositiva 9: higiene continua, seguridad primero y decisiones con métricas.

| Principio | Cómo se aplicó |
|---|---|
| **Higiene continua (regla del Boy Scout)** | La duplicación del período se corrigió al pasar por el código, mientras se escribía este documento, sin abrir una tarea aparte. Lo mismo ocurrió con el parámetro ignorado que encontró PMD |
| **Seguridad primero** | Ninguna refactorización se hizo sin el arnés de 84 pruebas en verde antes y después. El interbloqueo se corrigió con una prueba que primero falló |
| **Toma de decisiones con métricas** | McCabe detectó 3 métodos en riesgo y el MI un método largo que McCabe no veía. La siguiente inversión (`ReglaMatricula`) se justifica con el método de MI más bajo que queda y una cirugía de escopeta documentada |

Próximos pasos priorizados:

| Prioridad | Tarea | Deuda que paga |
|---|---|---|
| 1 | Marcar el check de CI como obligatorio en `main` | Protege lo logrado |
| 2 | SonarCloud con la puerta de calidad del §8 | Vigilancia continua de D8 y D10 |
| 3 | `ReglaMatricula` (Replace Conditional with Polymorphism), midiendo McCabe y MI antes y después | D6, D13 |
| 4 | Flyway, separar los datos demo y agregar un `Dockerfile` | D1, D2 |
| 5 | Spring Session JDBC y notificador SMTP | D3, D4 |
| 6 | Verificador académico real con Strangler Fig (§6) y API `/api/v1` | D5 |

Hacia la Semana 13 (mantenimiento según ISO/IEC 14764 y análisis de impacto del cambio), el proyecto ya tiene la base para analizar el impacto de un cambio:

- Las reglas de arquitectura dicen qué capas puede tocar un cambio.
- El registro de deuda dice dónde está el riesgo.
- El arnés de pruebas dice si el comportamiento cambió.

---

## 10. Cómo reproducir las cifras

Desde `Prototipo/`:

```bash
# 84 pruebas, reglas de arquitectura y umbral de cobertura (Docker para la parte de PostgreSQL)
./mvnw clean verify
# Reporte de cobertura: target/site/jacoco/index.html

# Complejidad ciclomática de todos los métodos (PMD) e Índice de Mantenibilidad por método
./mvnw -f metricas/pom.xml pmd:pmd
python3 metricas/mantenibilidad.py metricas/target/pmd.xml
TOP=20 python3 metricas/mantenibilidad.py metricas/target/pmd.xml   # los 20 métodos de MI más bajo
```

| Archivo | Qué hace |
|---|---|
| `metricas/mccabe.xml` | Regla `CyclomaticComplexity` con umbral 1, para que PMD liste **todos** los métodos |
| `metricas/pom.xml` | Proyecto auxiliar que ejecuta PMD sobre `src/main/java`; no forma parte de la build |
| `metricas/mantenibilidad.py` | Volumen de Halstead por método y MI en las dos escalas. Solo usa la biblioteca estándar de Python |

Historial de la v1.1:

```bash
git log --oneline 782efa6..HEAD
```
