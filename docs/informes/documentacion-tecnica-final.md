# Documento técnico final — Sección Crítica

**Curso:** Construcción de Software II – SW707 | Universidad Nacional de Ingeniería
**Entregable:** v2.0 (Examen Final)
**Integrantes:** Suazo Zanabria Dino, Chavez Oliva Carlos
**Docente:** Anibal Guillen
**Fecha:** 2026-12-18
**Repositorio:** <https://github.com/SuazoDino/SeccionCritica>
**Aplicación desplegada:** <https://seccion-critica.onrender.com>

Este documento describe el sistema **tal como está implementado y desplegado en la versión final**. Mantiene la
estructura del [documento técnico del parcial](documentacion-tecnica-parcial.md) (v1.0) y señala qué cambió
desde entonces. La relación criterio por criterio con la rúbrica del examen final está en
[`../examen-final.md`](../examen-final.md).

---

## 1. Descripción del problema y usuarios

### 1.1 Problema

En la apertura de la matrícula universitaria muchos estudiantes intentan inscribirse **al mismo tiempo** en
secciones con pocos cupos. Sin control se producen:

- **Sobrecupo:** más matriculados que vacantes.
- **Reglas académicas ignoradas:** prerrequisitos no aprobados, exceso de créditos, dos secciones del mismo curso.
- **Cruces de horario** entre prácticas.
- **Matrícula fuera de plazo** cuando el período no está abierto.
- **Caída o degradación** si un servicio externo falla en la hora pico.

### 1.2 Usuarios y actores

| Actor | Rol en la versión final |
|---|---|
| **Estudiante** | Activa su cuenta por correo, inicia sesión con su código UNI, consulta la oferta, se matricula, se cambia de sección, se retira, entra a la lista de espera, ve su horario, su historial y su avance, y descarga su constancia (PDF) y su horario (iCalendar). |
| **Coordinación académica (administrador)** | Gestiona cursos, secciones, horarios, docentes y cupos; registra alumnos; abre o cierra la matrícula (también a una hora exacta); ve la ocupación en vivo, la bitácora y las métricas; exporta listados (CSV). |
| **Servicio de verificación académica** (externo) | Confirma que el estudiante puede matricularse. Hay un simulador configurable y un cliente HTTP real, enrutados con Strangler Fig. |
| **Brevo** (externo) | Envía los correos de activación y recuperación por API HTTP. |

### 1.3 Objetivo

Un portal de matrícula que **nunca exceda el cupo**, que respete todas las reglas académicas y el calendario,
que se degrade de forma controlada si un servicio externo falla, y que funcione en la nube con usuarios reales.

---

## 2. Alcance y requisitos

### 2.1 Alcance implementado

**Estudiante**
- Activación de cuenta con enlace de un solo uso (vence en 72 h), inicio de sesión con código UNI y "recordarme".
- Oferta con el **estado de cada sección** (disponible, matriculado, llena, en espera, cruce, fuera de plazo…).
- Matrícula, cambio de sección y retiro, con liberación inmediata del cupo.
- **Lista de espera:** al liberarse un cupo se asigna solo al primero de la fila.
- Mi horario (vista semanal, exportable a iCalendar), historial de movimientos, constancia PDF.
- Mi avance: cursos aprobados, en curso y pendientes, agrupados por ciclo.
- Modo oscuro automático según el sistema operativo.

**Coordinación académica**
- Ocupación en vivo de todas las secciones y detalle con matriculados y lista de espera.
- Cursos y secciones: crear, editar, activar/desactivar y eliminar (si no tienen historia); horarios de teoría y
  práctica; **docente por sección** (solo informativo).
- Alumnos: registro con envío automático del enlace, edición, desactivación, eliminación de registros erróneos,
  desbloqueo, reenvío del enlace y matrícula asistida.
- Calendario: modo **Abierta / Cerrada / Según el calendario**; en el último, la matrícula abre y cierra sola a
  la **fecha y hora exactas** (hora de Lima).
- Bitácora de cambios (quién cambió qué) y métricas (`/actuator/metrics`, solo para el administrador).
- Exportaciones CSV: matrículas, lista de una sección y padrón de alumnos.

**Datos reales:** plan de estudios de Ingeniería de Software (UNI, plan 2021, 88 cursos) y oferta del período
2027-I para 8.º ciclo. El plan se carga **una sola vez** (tabla `semilla`): lo que la coordinación borra o
cambia no revive al reiniciar el servidor.

### 2.2 Cambios respecto a la v1.0

| v1.0 (parcial) | Versión final |
|---|---|
| Perfil de estudiante elegido sin autenticación | Spring Security: login, contraseñas BCrypt, CSRF, bloqueo tras intentos fallidos, roles alumno/admin |
| Reglas como condicionales en el servicio | Tabla de reglas polimórficas (`ReglaMatricula`) |
| Sin lista de espera ni historial | Lista de espera con asignación automática e historial |
| Verificador simulado | Simulado + cliente HTTP real enrutados por porcentaje (Strangler Fig) |
| H2 en memoria / PostgreSQL local | PostgreSQL en la nube (Render) con despliegue automático por Blueprint |
| Sin correo | Correo real con la API de Brevo |
| Sin medición de rendimiento ni cobertura | Profiling con JFR, ×2,4–3 de throughput; JaCoCo, PIT, SpotBugs, CodeQL |
| Sin panel de administración | Panel completo de coordinación |

### 2.3 Requisitos no funcionales verificados

| Requisito | Criterio | Evidencia |
|---|---|---|
| Consistencia de cupos | Con N solicitudes simultáneas por la última vacante gana exactamente una. | `ultimoCupoTieneUnSoloGanador` en H2 y PostgreSQL; prueba de carga sin sobreventa en 15 secciones |
| Rendimiento | `/oferta` con 50 alumnos concurrentes, 512 MB: p95 < 1 s | [rendimiento](rendimiento.md): 83–105 req/s, p95 0,71–0,99 s |
| Degradación controlada | Si la verificación externa falla o tarda: rechazo claro, sin consumir cupo. | `VerificacionAcademicaServiceTest`, `ServicioExternoCaidoTest` |
| Seguridad | Sin acceso del alumno al panel; CSRF; sin trazas ni secretos en respuestas o logs. | `AccesoTest`, `PaginasTest`, SpotBugs + FindSecBugs, CodeQL |
| Persistencia | Los cambios de la coordinación sobreviven a reinicios y despliegues. | `PlanSoftwareTest`; prueba manual con PostgreSQL en modo producción |

---

## 3. Arquitectura y decisiones técnicas

### 3.1 Vista general

```
Navegador (Thymeleaf + matricula.js + SweetAlert2; modo oscuro por prefers-color-scheme)
        │  HTTPS (Render)
        ▼
seguridad/   Spring Security: login, BCrypt, CSRF, roles, bloqueo por intentos, sesión vencida
controller/  Matricula · Panel · Admin · Cuenta · ManejadorErrores (@ControllerAdvice)
        │
        ▼
service/     MatriculaService (fachada) ──► reglas/ReglasMatricula (tabla de 7 reglas)
        ├──► VerificacionAcademicaService ──► VerificadorEnrutado ──► simulado | HTTP real
        │       timeout · retry · circuit breaker (Resilience4j)
        ├──► MatriculaCommandService (@Transactional, SELECT … FOR UPDATE, orden fijo)
        ├──► AdminService · CalendarioAcademico · CuentaService · ReporteService · ConstanciaService
        └──► Notificador (registro en log | Brevo por API HTTP) · Bitacora · Metricas (Micrometer)
        │
        ▼
repository/  JdbcClient con SQL explícito
        │
        ▼
PostgreSQL 17 (prod, Render) / H2 (local y pruebas) — schema.sql con CHECK, PK, FK y secuencias
```

Las dependencias entre capas se verifican con reglas ejecutables de ArchUnit
([`ArquitecturaTest`](../../Prototipo/src/test/java/pe/uni/seccioncritica/arquitectura/ArquitecturaTest.java)).

### 3.2 Decisiones clave

| Decisión | Alternativa | Justificación |
|---|---|---|
| Spring Boot 4.1.3 + Java 21 | Node.js | Tipado estático, transacciones declarativas, ecosistema de seguridad maduro. |
| JDBC (`JdbcClient`) con SQL explícito | JPA/Hibernate | El `SELECT … FOR UPDATE` y el orden de bloqueos quedan visibles y auditables. |
| Bloqueo pesimista por fila | Optimista con versión | En la apertura la contención sobre una misma sección es el caso normal (§8). |
| Verificación externa **antes** de la transacción | Dentro | Una falla externa no retiene bloqueos ni consume cupos. |
| Reglas como tabla de objetos | `if` encadenados | Una regla nueva es una fila nueva; oferta, matrícula y espera usan la misma tabla. |
| Thymeleaf renderizado en el servidor | SPA | Menos superficie de ataque, sin compilación de frontend, funciona sin JavaScript. |
| Render (Docker + PostgreSQL) con Blueprint | Railway, VPS | Despliegue reproducible desde `render.yaml`; conecta base y app sin pasos manuales. |
| Brevo por API HTTP | SMTP | Render bloquea SMTP saliente en su plan gratuito. |

### 3.3 Modelo de datos

Tablas en [`schema.sql`](../../Prototipo/src/main/resources/schema.sql):

| Grupo | Tablas | Restricciones destacadas |
|---|---|---|
| Plan y oferta | `curso`, `seccion`, `sesion` | `CHECK (cupo_disponible BETWEEN 0 AND cupo_maximo)`; sesiones de 07:00 a 22:00 con `fin > inicio` |
| Estudiante | `estudiante`, `aprobado`, `cuenta`, `recuperacion` | Contraseña solo como hash BCrypt; enlaces de un solo uso con vencimiento |
| Matrícula | `matricula`, `lista_espera`, `historial` | PK estudiante–sección; `UNIQUE` en lista de espera |
| Operación | `administrador`, `calendario`, `bitacora`, `semilla` | Modo de matrícula restringido con `CHECK`; `semilla` marca el plan como cargado |

---

## 4. Dependencias y reúso

### 4.1 Construcción con reúso

| Dependencia directa | Propósito | Alcance |
|---|---|---|
| `spring-boot-starter-webmvc`, `-thymeleaf` | Controladores y vistas | compile |
| `spring-boot-starter-security` | Autenticación, CSRF, roles | compile |
| `spring-boot-starter-jdbc` | `JdbcClient`, transacciones, HikariCP | compile |
| `spring-boot-starter-actuator` | Salud y métricas (Micrometer) | compile |
| `resilience4j-circuitbreaker` / `-retry` | Resiliencia del borde externo | compile |
| `openpdf` | Constancia de matrícula en PDF | compile |
| `postgresql`, `h2` | Bases de datos | runtime |
| `spring-boot-starter-test`, Testcontainers, ArchUnit | Pruebas | test |

Las versiones de Spring, Tomcat, Jackson, Logback y Micrometer las fija el parent `spring-boot-starter-parent:4.1.3`.
Dependabot propone las actualizaciones y el CI las valida.

### 4.2 Construcción para el reúso

- `ReglaMatricula`: cada regla es una implementación intercambiable; `ReglasMatricula` las ordena.
- `VerificadorAcademico` y `Notificador` son interfaces con varias implementaciones elegidas por configuración.
- `PlazoMatricula` desacopla las reglas del calendario concreto.
- `ReglasMatriculaTestBase` define las pruebas de reglas y concurrencia una vez; se ejecutan contra H2 y PostgreSQL.

### 4.3 Riesgos y seguridad de la cadena de suministro

| Riesgo | Mitigación |
|---|---|
| Vulnerabilidades conocidas en dependencias | OWASP Dependency-Check en CI (umbral CVSS 7.0) y Dependabot ([informe](semana-14-dependency-check.md)) |
| Defectos de seguridad en el código | SpotBugs + FindSecBugs y CodeQL en cada push |
| Imágenes base alteradas | Imágenes Docker fijadas por *digest* |
| Secretos en el repositorio | Variables de entorno en Render (`sync: false`); nada sensible en `application*.properties` |

### 4.4 Licencias

Apache 2.0 ([`LICENSE`](../../LICENSE)). Las dependencias usan Apache 2.0, EPL/MPL, BSD o MIT, todas compatibles;
no hay dependencias GPL. Detalle en [análisis de dependencias](../tecnica/analisis-dependencias.md).

---

## 5. Problemas de runtime

### 5.1 Condición de carrera por la última vacante

**Problema.** Dos transacciones leen `cupo_disponible = 1` a la vez y ambas matriculan: sobrecupo. Lo mismo con
un estudiante que envía dos solicitudes simultáneas que juntas superan sus créditos o se cruzan.

**Solución.** [`MatriculaCommandService`](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java)
bloquea con `SELECT … FOR UPDATE` **siempre en el orden estudiante → sección**. El `CHECK` de `seccion` es la
última barrera.

### 5.2 Interbloqueo al asignar desde la lista de espera

**Problema.** Al retirarse un alumno, la vacante se asigna al primero de la fila; eso bloquea a un segundo
estudiante dentro de la misma transacción y podía cruzarse con otra en orden inverso.

**Solución.** Orden fijo de bloqueos también en la asignación desde la espera (commit `1b4be6a`) y
`lock_timeout` de 5 s.

### 5.3 Contención y esperas acotadas

| Límite | Valor | Dónde |
|---|---|---|
| Espera por un bloqueo de fila | 5 s | `SET lock_timeout` (PostgreSQL) |
| Transacción de matrícula | 10 s | `@Transactional(timeout = 10)` |
| Pool de conexiones en producción | 5 conexiones, renovación a los 4 min | `application-prod.properties` (bases gratuitas cortan conexiones inactivas) |
| Llamada al servicio externo | 2 s, fuera de la transacción | `resiliencia.verificacion.timeout` |

Al vencer un límite se revierte la transacción y el alumno ve "Hay muchas solicitudes en este momento".

### 5.4 Datos que revivían al reiniciar

**Problema detectado en producción.** El script del plan se ejecutaba en cada arranque y volvía a crear las
secciones borradas por la coordinación y a duplicar los horarios editados.

**Solución.** Cada sentencia del script se condiciona a que no exista la marca `plan-software` en la tabla
`semilla`, que se escribe al final de la primera carga. Las bases que ya tenían el plan se marcan solas.
Prueba: `PlanSoftwareTest`.

---

## 6. Contratos y programación defensiva

### 6.1 Diseño por contrato

Los contratos están en el código (Javadoc `Pre`/`Post`/invariantes) y se hacen cumplir con excepciones de
dominio. Detalle: [contratos y concurrencia](../tecnica/contratos-matricula-y-concurrencia.md).

| Componente | Precondición | Postcondición | Invariante |
|---|---|---|---|
| `matricular` | Estudiante y sección existen y están activos; dentro del plazo; verificación externa aprobada | Una sola matrícula estudiante–sección; cupo −1 | `0 ≤ cupo_disponible ≤ cupo_maximo`; créditos ≤ máximo; sin cruces |
| `retirar` | Existe la matrícula | Cupo +1; si hay espera, se asigna al primero | El cupo nunca supera el máximo |
| `cambiar` | Matriculado en otra sección del mismo curso | Sale de una y entra a otra en la misma transacción | Nunca queda en dos secciones del curso |
| `Seccion` (record) | — | — | El constructor rechaza cupos fuera de rango |

### 6.2 Programación defensiva

- **Entradas no confiables:** validación en el servidor de códigos (8 dígitos y una letra), correos (dominios
  permitidos), horarios, cupos y nombres; el formulario es solo una ayuda.
- **No confiar en el cliente:** el servidor vuelve a leer y bloquear la sección; el botón deshabilitado no
  garantiza nada, la PK sí.
- **Defensa en profundidad:** `CHECK`, PK, FK y `UNIQUE` en la base.
- **SQL parametrizado** en todas las consultas.
- **Sin filtración:** sin trazas en respuestas; correos enmascarados en los logs (`d***@uni.pe`); el enlace de
  activación nunca se registra.
- **Inyección CSV:** las celdas que empiezan con `= + - @` se escapan al exportar.
- **Redirecciones seguras:** el regreso tras un formulario vencido solo va a páginas fijas del portal.

---

## 7. Estrategia de errores, excepciones y logging

### 7.1 Jerarquía de excepciones

```
RuntimeException
└── SeccionCriticaException (abstracta)
    ├── MatriculaRechazadaException          → vuelve a la página con el motivo
    │   ├── CupoNoDisponibleException
    │   ├── PrerrequisitoNoCumplidoException
    │   ├── CreditosExcedidosException
    │   ├── CruceDeHorarioException
    │   └── EstudianteNoHabilitadoException
    ├── DatosInvalidosException              → formulario del admin con el error
    ├── ClaveInvalidaException / EnlaceInvalidoException → activación y cambio de contraseña
    ├── CorreoNoEnviadoException             → aviso "el correo no salió, reenvía el enlace"
    ├── RecursoNoEncontradoException         → 404
    └── ServicioExternoNoDisponibleException → 503
```

### 7.2 Política

| Falla | Tratamiento | Usuario | Log |
|---|---|---|---|
| Regla de negocio | Rollback | Mensaje específico | `WARN evento=matricula_rechazada regla=… motivo=…` |
| Contención de la base | Rollback | "Intenta nuevamente" | `WARN` |
| Servicio externo caído | Rechazo antes de la transacción | 503 claro | `WARN evento=verificacion_academica_fallida causa=…` |
| Correo rechazado por Brevo | El registro se conserva | Aviso para reenviar | `ERROR evento=correo_fallido motivo=…` |
| Formulario con token CSRF vencido | Vuelve a su página | Aviso de página desactualizada | `INFO` |
| Error inesperado | `ManejadorErrores` | 500 genérico | `ERROR` con stack trace |

Más de 40 eventos `clave=valor` permiten filtrar los logs de Render sin reproducir el caso.

---

## 8. Concurrencia

### 8.1 Escenario

A la hora de apertura todos los alumnos entran a la vez y compiten por las mismas secciones. Un mismo alumno
puede enviar solicitudes simultáneas desde dos pestañas.

### 8.2 Estrategia

Bloqueo pesimista (`SELECT … FOR UPDATE`) con orden fijo estudiante → sección, límites de espera (§5.3) y la
restricción `CHECK` como barrera final. Se descartó el bloqueo optimista porque, con alta contención sobre una
misma fila, produce reintentos en cascada.

### 8.3 Evidencia

- `ultimoCupoTieneUnSoloGanador`: 5 hilos liberados a la vez con `CountDownLatch`; gana exactamente uno.
  Se ejecuta en H2 y en PostgreSQL 17 (Testcontainers).
- Prueba de carga con 50 alumnos disputando las mismas secciones: matrículas = cupo máximo en las 15 secciones,
  **sin sobreventa** ([rendimiento](rendimiento.md)).

---

## 9. Tolerancia a fallas e integración

| Mecanismo | Configuración | Prueba |
|---|---|---|
| Timeout | 2 s | `timeoutSeConvierteEnRechazoControlado` |
| Reintentos | 3 intentos | `reintentaFallasTransitoriasYLuegoConfirma` |
| Circuit breaker | Ventana 4, umbral 50 %, abierto 5 s | `circuitBreakerAbiertoDejaDeLlamarAlServicioCaido` |
| Strangler Fig | `VERIFICACION_ACADEMICA_PORCENTAJE` 0–100 | `StranglerFigVerificacionTest` |
| Correo transaccional | Se envía después del commit | `NotificadorBrevoTest` |
| Rollback | `@Transactional` | `retiroHaceRollbackSiFallaLaLiberacionDelCupo` |

---

## 10. Despliegue y operación

### 10.1 Infraestructura

| Pieza | Implementación |
|---|---|
| Imagen | [`Prototipo/Dockerfile`](../../Prototipo/Dockerfile): JDK → JRE en dos etapas, *digest* fijo, usuario sin privilegios |
| Nube | Render: servicio web Docker + PostgreSQL, definidos en [`render.yaml`](../../render.yaml) |
| Secretos | `ADMIN_CLAVE`, `BREVO_API_KEY`, `CORREO_REMITENTE` (no se guardan en el repositorio) |
| Despliegue | Automático en cada push a `main` que pasa el CI |
| Salud | `/actuator/health` (liveness/readiness), usado por Render |
| Correo | Brevo por API HTTP |

### 10.2 Configuración y *feature flags*

Perfiles `local`, `demo`, `postgres` y `prod`. Flags: modo de matrícula en caliente (Admin → Calendario),
`APLICAR_PLAZO_MATRICULA`, `VERIFICACION_ACADEMICA_PORCENTAJE` y `CORREO_PROVEEDOR`.

### 10.3 Lecciones de la operación real

| Incidente | Causa | Acción |
|---|---|---|
| Secciones borradas que reaparecían | Script del plan ejecutado en cada arranque | Carga única con tabla `semilla` (§5.4) |
| App caída con 502 | Incidente de Render que impedía encender servicios gratuitos dormidos | Instancia de pago sin suspensión por inactividad |
| Correos rechazados (401) | Brevo bloqueó la nueva IP de salida | Autorización de IP / desactivar restricción por IP para claves API |
| Sesiones cerradas tras un deploy | Las sesiones viven en memoria | Evitar despliegues durante el uso; "recordarme" para el alumno |

---

## 11. Pruebas y resultados

### 11.1 Estrategia

| Tipo | Herramienta | Qué cubre |
|---|---|---|
| Unitarias | JUnit 6 | Modelo, reglas, nombres, avance, CSV, calendario |
| Integración | Testcontainers (PostgreSQL 17) y H2 | Reglas, contratos, rollback y carreras sobre el motor real |
| Web | MockMvc + Spring Security Test | Flujos de alumno y admin, acceso por rol, CSRF |
| Arquitectura | ArchUnit | Dependencias entre capas |
| Mutación | PIT | Calidad de las pruebas de reglas |
| Carga | Generador propio + JFR | Rendimiento y ausencia de sobreventa |

### 11.2 Resultados

`./mvnw clean verify` (Java 21, Docker activo), 18 de diciembre de 2026:

| Métrica | Resultado |
|---|---|
| Pruebas | **215**, 0 fallos, 0 errores |
| Cobertura de líneas (JaCoCo) | **96,7 %** (mínimo exigido 85 %) |
| Cobertura de ramas | **86,4 %** (mínimo exigido 75 %) |
| SpotBugs + FindSecBugs | 0 hallazgos |
| CI en GitHub (CI y CodeQL) | En verde en el último commit |

---

## 12. Limitaciones y trabajo futuro

### 12.1 Limitaciones

- Una sola carrera cargada (Ingeniería de Software, código I3); no hay selección de carrera en el registro.
- Las sesiones viven en memoria: un despliegue cierra las sesiones abiertas.
- Esquema inicializado con `schema.sql`, sin migraciones versionadas.
- La base gratuita de Render vence a los 30 días; para uso permanente se debe pasar a Neon (`DB_URL`) o a un plan de pago.
- La verificación académica real no existe todavía: el cliente HTTP está listo, pero sin un servicio que llamar.
- El registro de alumnos es uno por uno; no hay importación masiva.

### 12.2 Trabajo futuro

- Importación de alumnos desde CSV con validación por fila.
- Varias carreras y nombre separado en apellidos y nombres.
- Migraciones con Flyway y sesiones persistentes (Spring Session JDBC).
- Trazas con OpenTelemetry si la verificación académica pasa a ser un servicio obligatorio.
