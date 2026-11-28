# Semana 12 aplicada a Sección Crítica: refactorización, deuda técnica y calidad (v1.1)

Este documento aplica al proyecto los temas de la Semana 12: red de pruebas, fronteras entre capas, análisis estático, complejidad ciclomática, catálogo de refactorizaciones de Fowler, deuda técnica y el patrón Strangler Fig.

Parte de la v1.0 entregada en el parcial y llega a la **v1.1** actual. Todas las cifras se midieron sobre el código del repositorio; al final se explica cómo reproducirlas.

| | v1.0 (parcial) | v1.1 (actual) |
|---|---|---|
| Pruebas automatizadas | 37 | **84** (0 fallos) |
| Cobertura de líneas (JaCoCo) | no medida | **94,7 %** (1040 de 1098) |
| Cobertura de ramas | no medida | **77,6 %** (284 de 366) |
| Reglas de arquitectura automatizadas | 0 | **5** (ArchUnit) |
| Integración continua | no | **GitHub Actions** en cada push y pull request |
| Métodos con complejidad ciclomática ≥ 10 | 0 | **0** (llegaron a 3 y se refactorizaron; ver §4) |
| Máximo de complejidad por método | menor que 10 | **9** |

---

## 1. Contexto: qué cambió desde la v1.0

La v1.0 era un monolito web en capas (`controller → service → repository → model`) con matrícula concurrente y control de cupos mediante `SELECT … FOR UPDATE`. En la v1.1 se agregaron funciones nuevas sobre esa misma arquitectura.

| Área | Funciones nuevas | Commit |
|---|---|---|
| Acceso | Activación de cuenta en el primer acceso, bloqueo tras 5 intentos fallidos, "Mi perfil" con cambio de contraseña, sesión de 30 minutos, cookie "recordarme" con clave configurable | `b93e79a`, `b540f70` |
| Matrícula | Lista de espera con asignación automática, historial de movimientos, constancia en PDF | `4e7f1ff`, `1b4be6a` |
| Administración | Panel con rol `ADMIN`: ocupación de cupos, cambio de cupo, creación de cursos, secciones y alumnos | `4e7f1ff` |
| Interfaz | Oferta que anticipa por qué una sección no está disponible, portal del estudiante con Inicio, menú con íconos, Mi perfil y logo | `748266a`, `82de908`, `dd7d920` |
| Calidad | CI, JaCoCo, ArchUnit, refactorizaciones medidas | `2ccf669`, `5b5e52e`, `a4693e4` |

Tamaño actual, sin contar líneas en blanco:

| Capa | Archivos | Líneas |
|---|---|---|
| `controller/` | 6 | 431 |
| `service/` | 13 | 1137 |
| `repository/` | 8 | 466 |
| `model/` | 24 | 264 |
| `seguridad/` | 7 | 242 |
| `exception/` | 11 | 60 |
| Plantillas HTML | 9 | 895 |
| Pruebas | 12 | 1164 |

Las pruebas tienen casi tantas líneas como todo el código de servicio. Esa es la red que permitió refactorizar sin miedo.

---

## 2. Red de seguridad: pruebas antes de refactorizar

> Concepto de la Semana 12: no se refactoriza sin pruebas que detecten si cambió el comportamiento.

### 2.1 Qué cubren las 84 pruebas

| Clase de prueba | Pruebas | Qué protege |
|---|---|---|
| `MatriculaServiceH2Test` | 18 | Reglas académicas, carreras con hilos, lista de espera, interbloqueo y estado de la oferta, sobre H2 |
| `MatriculaServicePostgresTest` | 18 | **Las mismas 18** contra PostgreSQL 17 real (Testcontainers) |
| `AccesoTest` | 16 | Login, CSRF, activación, bloqueo por intentos, cambio y recuperación de contraseña, cookie de sesión vieja |
| `PaginasTest` | 8 | Recorrido de la demo por HTTP y enlaces mal formados (nunca un 500) |
| `FuncionesTest` | 8 | Lista de espera, historial, constancia PDF, separación de roles, panel de administración |
| `InicioServiceTest` | 5 | Página de inicio con **fechas fijas** (no depende del día en que se ejecute) |
| `ArquitecturaTest` | 5 | Reglas de capas (ver §3) |
| `VerificacionAcademicaServiceTest` | 3 | Reintento, timeout y circuit breaker |
| `SeccionTest` | 2 | Invariante de cupos del modelo |
| `ServicioExternoCaidoTest` | 1 | Respuesta 503 cuando cae el servicio externo |

`ReglasMatriculaTestBase` define las pruebas una sola vez y dos subclases las ejecutan contra H2 y contra PostgreSQL. Así se prueba que las reglas no dependen de la base de datos.

### 2.2 Integración continua

`.github/workflows/ci.yml` ejecuta `mvnw verify` en cada push a `main` y en cada pull request:

1. Compila con Java 21.
2. Ejecuta las 84 pruebas, incluidas las de PostgreSQL con Testcontainers (el runner de GitHub trae Docker).
3. Ejecuta las reglas de arquitectura.
4. **Falla si la cobertura de líneas baja de 85 %** (propiedad `cobertura.minima` del `pom.xml`).
5. Publica el reporte de JaCoCo como artefacto y escribe el porcentaje en el resumen de la ejecución.

### 2.3 La red funcionando: una prueba que detecta el defecto

Para demostrar que una prueba sirve, hay que verla fallar con el defecto. Con el interbloqueo de la lista de espera (§6, D7) se hizo así:

1. Se escribió `elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo`, que reproduce el cruce con dos hilos.
2. Con la corrección aplicada, pasa en H2 y en PostgreSQL.
3. Se volvió temporalmente al bloqueo anterior y la prueba **falló en ambas bases** (el retiro quedó esperando más de 3 s).
4. Se restauró la corrección.

---

## 3. Fronteras entre capas: pruebas de arquitectura

> Concepto: la arquitectura que no se verifica se erosiona. Las fronteras deben fallar en la compilación, no en una revisión manual.

`Prototipo/src/test/java/pe/uni/seccioncritica/arquitectura/ArquitecturaTest.java` usa ArchUnit con 5 reglas:

| Regla | Qué impide |
|---|---|
| Las capas solo dependen hacia abajo | Que un controlador use un repositorio sin pasar por un servicio |
| El modelo no depende de otras capas ni de Spring | Que el dominio quede atado al framework |
| Las excepciones solo conocen el modelo | Que una excepción arrastre lógica de servicio |
| Los controladores no usan JDBC | SQL fuera de los repositorios |
| No hay ciclos entre paquetes | Dependencias circulares |

La regla del modelo influyó en el diseño. `CalendarioAcademico` necesita leer la configuración de Spring (`@Value`), así que vive en `service/` y no en `model/`. El modelo solo recibe objetos simples como `FechaClave`.

Todas las funciones nuevas de la v1.1 respetan las 5 reglas.

---

## 4. Complejidad ciclomática (McCabe)

> Concepto: la complejidad ciclomática cuenta los caminos independientes de un método. A partir de 10 se considera difícil de probar y de mantener.

### 4.1 Medición

Se midió con PMD 7.7 (regla `CyclomaticComplexity`) sobre los 285 métodos del código de producción.

| Medición | Antes del refactor | Después del refactor |
|---|---|---|
| Métodos con complejidad ≥ 10 | **3** | **0** |
| Máximo | 11 | 9 |
| Promedio | 1,72 | 1,68 |
| Métodos entre 6 y 9 | 11 | 14 |

### 4.2 Hallazgo: la deuda entró con las funciones nuevas

En la v1.0 ningún método llegaba a 10. Al agregar la v1.1 sin medir, tres métodos lo superaron:

| Método | Antes | Después | Refactorización aplicada |
|---|---|---|---|
| `CuentaService.validar` | 11 | 7 | Cadena de `if` reemplazada por una **tabla de reglas** (`ReglaClave`) |
| `InicioService.avisos` | 11 | 6 | **Extract Method** por tipo de aviso: `avisosDeLaFila`, `avisoDeLaFila`, `avisosDeEspera`, `cierreMatricula` |
| `AdminService.bloque` | 10 | 1 | **Extract Method**: `dia(...)` y `validarFranja(...)` |

Commit: `5b5e52e`. Las 84 pruebas pasaron antes y después sin cambios: el comportamiento es el mismo.

Por ejemplo, en `CuentaService` el método antes tenía cuatro `if`, varios con `||`:

```java
if (clave == null || clave.length() < 8) throw …;
if (clave.getBytes(UTF_8).length > 72) throw …;
if (clave.chars().noneMatch(Character::isLetter) || clave.chars().noneMatch(Character::isDigit)) throw …;
if (!clave.equals(confirmacion)) throw …;
```

Ahora los requisitos son datos y el método solo los recorre:

```java
private static final List<ReglaClave> REGLAS_CLAVE = List.of(
        new ReglaClave(c -> c.length() < 8, "La contraseña debe tener al menos 8 caracteres."),
        new ReglaClave(c -> c.getBytes(UTF_8).length > 72, "La contraseña es demasiado larga (máximo 72 caracteres)."),
        new ReglaClave(c -> c.chars().noneMatch(Character::isLetter), "La contraseña debe combinar letras y números."),
        new ReglaClave(c -> c.chars().noneMatch(Character::isDigit), "La contraseña debe combinar letras y números."));

for (var regla : REGLAS_CLAVE)
    if (regla.incumple().test(texto)) throw new ClaveInvalidaException(regla.mensaje());
```

Agregar un requisito nuevo es agregar una fila, y la complejidad de `validar` no sube.

### 4.3 Métodos a vigilar (complejidad entre 7 y 9)

| Método | Complejidad | Motivo | Acción propuesta |
|---|---|---|---|
| `AdminService.crearAlumno` | 9 | Valida 6 campos del formulario | Extraer un validador de `NuevoAlumno` |
| `AdminService.crearSeccion` | 8 | Valida curso, nombre, cupo y dos franjas | Igual que el anterior |
| `MatriculaService.evaluar` | 7 | Anticipa en la oferta las mismas reglas que la matrícula | Ver deuda D6 y Strangler Fig con `ReglaMatricula` (§7) |
| `CuentaService.cambiarClave` | 7 | Valida la contraseña actual y la nueva | Aceptable |
| `Movimiento.etiqueta` | 7 | `switch` con 6 casos | Aceptable: es un mapeo, no lógica |

---

## 5. Catálogo de Fowler aplicado

> Concepto: refactorizar es cambiar la estructura sin cambiar el comportamiento, en pasos pequeños con nombre.

| Refactorización (Fowler) | Dónde | Olor que resolvió |
|---|---|---|
| **Extract Method** | `MatriculaCommandService`: `verificarReglas` dividido en `verificarNoCursado` y `verificarReglasAcademicas` | La lista de espera necesitaba las reglas **sin** la de cupo; sin dividir, había que duplicarlas |
| **Extract Method** | `InicioService.avisos`, `AdminService.bloque` | Métodos largos con complejidad ≥ 10 (§4) |
| **Replace Conditional with table** (variante de *Decompose Conditional*) | `CuentaService.REGLAS_CLAVE` | Cadena de `if` que crecía con cada requisito |
| **Introduce Parameter Object** | `NuevoCurso`, `NuevaSeccion`, `NuevoAlumno` | Métodos del administrador que habrían recibido hasta 9 parámetros |
| **Extract Class** | `InicioService`, `CalendarioAcademico`, `ConstanciaService`, `ControlIntentos`, `SesionVencida`, `BarridoListaEspera` | Evitar que `MatriculaService` y `SeguridadConfig` se volvieran clases dios |
| **Replace Magic Number with Symbolic Constant** | `CUPO_MAXIMO_PERMITIDO`, `PRIMERA_HORA`, `ULTIMA_HORA`, `AVISO_RECIENTE`, `MINUTOS_SEMANA` | Números sueltos repetidos entre validaciones |
| **Encapsulate Conditional** (*Decompose Conditional*) | `SeccionOferta.abierta()`, `pocasVacantes()`, `CursoOferta.disponible()` | La plantilla repetía la condición "hay vacantes y nadie espera" |
| **Remove Dead Code** | Eliminación de `CuentaDemo` y de la lista de cuentas del login | Código que quedó sin uso al quitar la tarjeta de demostración |
| **Remove Unused Parameter / Middle Man** | `AccesoController` dejó de depender de `MatriculaService` | Dependencia que ya no se usaba |
| **Replace Duplicated Literal with Configuration** | El período "2026-II" estaba escrito en 3 lugares; ahora sale de `seccioncritica.periodo` (`a4693e4`) | Conocimiento duplicado: cambiar el período dejaba la constancia desactualizada |

### 5.1 Análisis estático: lo que encontró PMD

Con las reglas por defecto, PMD reportó dos observaciones:

| Hallazgo | Decisión |
|---|---|
| `VerificacionAcademicaService.rechazar`: parámetro `error` sin usar | **Era un defecto real**: el registro perdía la causa por la que falló el servicio externo. Corregido: ahora se registra (`5b5e52e`) |
| `InicioService.minutosHasta`: paréntesis innecesarios | Se aceptan: hacen explícita la precedencia en un cálculo modular |

---

## 6. Registro de deuda técnica (cuadrante de Fowler)

> Concepto: la deuda técnica no siempre es mala, pero hay que registrarla. El cuadrante distingue si se tomó **a propósito o sin darse cuenta** y si fue **prudente o imprudente**.

| | Deliberada | Inadvertida |
|---|---|---|
| **Prudente** | "Lo entregamos así y sabemos qué pagar después" | "Ahora sabemos cómo debimos hacerlo" |
| **Imprudente** | "No hay tiempo para diseñar" | "¿Qué es una capa?" |

| ID | Deuda | Cuadrante | Interés (qué cuesta no pagarla) | Estado |
|---|---|---|---|---|
| D1 | `schema.sql` se ejecuta en cada arranque, con `ALTER … IF NOT EXISTS` acumulados, en lugar de migraciones versionadas | Prudente, deliberada | Con varias instancias, todas ejecutan el script a la vez; no hay historial de cambios del esquema | Pendiente: Flyway |
| D2 | Los datos de demostración (alumnos y cursos) también se cargan en el perfil `postgres` | Prudente, deliberada | En producción aparecerían alumnos ficticios | **Pagada en parte**: la contraseña de demostración ya solo existe en el perfil `demo` (`data-demo.sql`) |
| D3 | Sesión HTTP en memoria del servidor | Prudente, deliberada | Detrás de un balanceador, el usuario pierde la sesión al cambiar de instancia | Pendiente: Spring Session JDBC |
| D4 | Los correos (activación, recuperación, avisos) solo se escriben en el registro | Prudente, deliberada | Fuera del modo demo, un alumno no puede activar su cuenta | Pendiente: notificador SMTP |
| D5 | Verificador académico simulado (`VerificadorAcademicoDemo`) | Prudente, deliberada | No hay integración real con el sistema académico | Plan: Strangler Fig (§7) |
| D6 | Las reglas de matrícula están en `MatriculaCommandService` y se repiten en `MatriculaService.evaluar` para anticiparlas en la oferta | Prudente, inadvertida (apareció al rediseñar la oferta) | Si se cambia una regla en un lugar y no en el otro, la pantalla promete algo que el servidor rechaza | Mitigada con la prueba `laOfertaAnticipaPorQueNoPuedesMatricularte`; plan: `ReglaMatricula` compartida (§7) |
| D7 | La asignación desde la lista de espera bloqueaba sección → estudiante, el orden inverso al de la matrícula: **interbloqueo posible** | Prudente, inadvertida | Un usuario recibía "intenta nuevamente" sin causa | **Pagada** (`1b4be6a`): `FOR UPDATE SKIP LOCKED` y barrido periódico; prueba que falla con el código anterior |
| D8 | Tres métodos con complejidad ≥ 10 en la v1.1 | Imprudente, deliberada (se priorizó entregar sin medir) | Métodos más difíciles de probar y cambiar | **Pagada** (`5b5e52e`, §4) |
| D9 | El período "2026-II" escrito a mano en 3 lugares | Prudente, inadvertida | Cambiar de período dejaba la constancia desactualizada | **Pagada** (`a4693e4`) |
| D10 | El JavaScript (búsqueda y filtros de la oferta, formularios) no tiene pruebas automáticas | Prudente, deliberada | Un error de JavaScript no lo detecta el CI | Verificado manualmente con Node; plan: pruebas de navegador |
| D11 | Si un formulario del administrador falla la validación, se pierde lo escrito | Prudente, deliberada | Mala experiencia al registrar datos | Pendiente |
| D12 | El calendario académico solo informa; no impide matricularse fuera de fechas | Prudente, deliberada | La regla de fechas no se aplica | Pendiente: convertirla en una `ReglaMatricula` |
| D13 | La evidencia de la v1.0 menciona 37 pruebas; hoy son 84 | Prudente, deliberada | Documentación desactualizada | Se conserva como registro histórico; este documento la actualiza |

**Resumen:** de 13 deudas, 4 están pagadas (D7, D8, D9 y parte de D2), 1 está mitigada con una prueba (D6) y 8 están pendientes con un plan definido. Casi todas son prudentes y deliberadas: se tomaron a conciencia para entregar el prototipo.

---

## 7. Strangler Fig: cómo crecer sin reescribir

> Concepto: en vez de reemplazar un sistema de golpe, se construye lo nuevo alrededor de lo viejo y se le va quitando tráfico hasta que lo viejo se puede retirar.

Ya se aplicó en pequeño dentro del proyecto:

| Dónde | Lo viejo | Lo nuevo que lo rodea |
|---|---|---|
| Acceso | Cuentas con contraseña fija `Matricula2026` | Activación por enlace; la contraseña fija sobrevive solo en el perfil `demo` |
| Notificaciones | `Notificador` es una interfaz y hoy la implementa `NotificadorRegistro` | Un `NotificadorCorreo` puede entrar por configuración sin tocar los servicios |
| Verificación académica | `VerificadorAcademico` es una interfaz; `VerificadorAcademicoDemo` simula el servicio | Ya está protegida con timeout, reintento y circuit breaker, lista para un servicio real |

Plan para la siguiente entrega, en orden:

1. **`ReglaMatricula` (paga D6 y D12).** Una interfaz con una clase por regla (ya cursado, cupo, prerrequisito, créditos, horario, fechas). La matrícula y la oferta usarían **la misma lista**, sin duplicación. Es *Replace Conditional with Polymorphism* y facilita atender a varias instituciones con reglas distintas.
2. **Verificador académico real (paga D5).** Una implementación HTTP de `VerificadorAcademico`, elegida por configuración. El simulado queda para pruebas y demo.
3. **API REST `/api/v1`.** Expone oferta, matrícula y retiro reutilizando los mismos servicios. Convive con las páginas Thymeleaf y permite una app móvil sin tocar el núcleo.

---

## 8. Preparación para la nube

| Aspecto | Estado |
|---|---|
| Salud y sondas (`/actuator/health`, liveness y readiness) | Listo |
| Control de cupos con varias instancias (`SELECT … FOR UPDATE` en la base, no en memoria) | Listo |
| Bloqueo por intentos con contador en la base (sirve con varias instancias) | Listo |
| Barrido de la lista de espera seguro con varias instancias | Listo |
| Cookie "recordarme" con clave fija (`RECORDARME_CLAVE`) | Listo |
| Primer administrador por variables (`ADMIN_USUARIO`, `ADMIN_CLAVE`) | Listo |
| Contraseña de demostración fuera de producción | Listo |
| Configuración por variables de entorno (`DB_URL`, `DB_PASSWORD`, `PORT`, `URL_PUBLICA`) | Listo |
| Migraciones versionadas | Pendiente (D1) |
| Sesión compartida entre instancias | Pendiente (D3) |
| Envío real de correos | Pendiente (D4) |
| `Dockerfile` de la aplicación | Pendiente |
| Análisis estático continuo con puerta de calidad (SonarCloud) | Pendiente |

---

## 9. Próximos pasos priorizados

| Prioridad | Tarea | Paga |
|---|---|---|
| 1 | Subir los commits y activar el check de CI como obligatorio en `main` | — |
| 2 | SonarCloud con puerta de calidad: cobertura ≥ 85 %, sin métodos con complejidad ≥ 10, sin defectos nuevos | Vigilancia continua de D8 |
| 3 | `ReglaMatricula`, midiendo McCabe antes y después | D6, D12 |
| 4 | Flyway, separar los datos demo y agregar el `Dockerfile` | D1, D2 |
| 5 | Spring Session JDBC y notificador SMTP | D3, D4 |
| 6 | Verificador académico real y API `/api/v1` | D5 |

---

## 10. Cómo reproducir las cifras

Desde `Prototipo/`:

```bash
./mvnw clean verify                          # 84 pruebas, ArchUnit y umbral de cobertura (requiere Docker para PostgreSQL)
# Reporte de cobertura: target/site/jacoco/index.html
```

Complejidad ciclomática con PMD. Se usa un conjunto de reglas con umbral 1 para listar **todos** los métodos:

```xml
<!-- mccabe.xml -->
<ruleset name="mccabe" xmlns="http://pmd.sourceforge.net/ruleset/2.0.0">
  <rule ref="category/java/design.xml/CyclomaticComplexity">
    <properties>
      <property name="methodReportLevel" value="1"/>
      <property name="classReportLevel" value="1"/>
    </properties>
  </rule>
</ruleset>
```

Se ejecuta con `maven-pmd-plugin` 3.26.0, configurando `<rulesets><ruleset>mccabe.xml</ruleset></rulesets>`, y el resultado queda en `target/pmd.xml`.

Historial de la v1.1:

```bash
git log --oneline 782efa6..HEAD
```
