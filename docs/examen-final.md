# Examen final · Cumplimiento de la Etapa II

Este documento relaciona cada componente de la Etapa II y cada criterio de la rúbrica del examen final con la
evidencia que ya está en el repositorio: código, pruebas, informes y commits. Parte de la versión aprobada en el
parcial (v1.0, `c5a5312`) y la evoluciona sin reiniciarla.

Fuente de la consigna: [`docs/ordenes/`](ordenes/) (Etapa II, sección 12, y rúbrica, sección 13).

## Resumen

| Criterio de la rúbrica | Peso | Estado | Dónde está |
|---|---:|:---:|---|
| Estados y construcción basada en tablas | 10 % | ✅ | [§1](#1-estados-y-construcción-basada-en-tablas-10-) |
| Configuración e internacionalización | 5 % | ✅ | [§2](#2-configuración-e-internacionalización-5-) |
| API / integración / distribución | 10 % | ✅ | [§3](#3-api--integración--distribución-10-) |
| Contenedorización | 5 % | ✅ | [§4](#4-contenedorización-5-) |
| Observabilidad | 10 % | ✅ | [§5](#5-observabilidad-10-) |
| Profiling y rendimiento | 10 % | ✅ | [§6](#6-profiling-y-rendimiento-10-) |
| Refactorización | 15 % | ✅ | [§7](#7-refactorización-15-) |
| Mantenimiento | 10 % | ✅ | [§8](#8-mantenimiento-10-) |
| Ingeniería reversa | 10 % | ✅ | [§9](#9-ingeniería-reversa-10-) |
| Reingeniería / modernización (incluye Legacy) | 10 % | ✅ | [§10](#10-reingeniería--modernización-y-legacy-10-) |
| Pruebas y evidencia técnica | 3 % | ✅ | [§11](#11-pruebas-y-evidencia-técnica-3-) |
| Documentación y calidad del código | 2 % | ✅ | [§12](#12-documentación-y-calidad-del-código-2-) |

✅ cumple con evidencia

---

## 1. Estados y construcción basada en tablas (10 %)

**Requisito:** máquina de estados, construcción *table-driven* u otra técnica equivalente cuando sea pertinente.

| Técnica | Implementación | Archivo |
|---|---|---|
| Tabla de reglas (*table-driven*) | Las 7 reglas de matrícula son una lista ordenada de objetos `ReglaMatricula`. La oferta, la matrícula y la lista de espera recorren esa misma tabla y se quedan con el primer impedimento. Agregar una regla es agregar una fila, sin tocar `if` en los servicios. | [`ReglasMatricula.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/ReglasMatricula.java) |
| Estados de una sección para el alumno | `EstadoSeccion` (11 estados: `DISPONIBLE`, `MATRICULADO`, `CAMBIO_POSIBLE`, `LLENA`, `EN_ESPERA`, `CRUCE`, `FUERA_DE_PLAZO`…). Cada estado sale de evaluar la tabla de reglas. | [`EstadoSeccion.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/model/EstadoSeccion.java) |
| Máquina de estados del período | `ModoMatricula`: `SEGUN_CALENDARIO` ⇄ `ABIERTA` ⇄ `CERRADA`. La base lo restringe con `CHECK`. | [`ModoMatricula.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/model/ModoMatricula.java) · [`schema.sql`](../Prototipo/src/main/resources/schema.sql) |
| Ciclo de vida de la cuenta | Registrada sin contraseña → activa (enlace de un solo uso) → bloqueada tras 5 intentos → desbloqueada a los 15 min o por la coordinación. | [`CuentaService.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/CuentaService.java) |
| Grafo de estados del agente | LangGraph: nodos tipados con transiciones condicionales y terminación controlada. | [`agent/app/graph.py`](../agent/app/graph.py) |

**Pruebas:** [`service/reglas/`](../Prototipo/src/test/java/pe/uni/seccioncritica/service/reglas/) (una prueba por regla) y `ReglasMatriculaTestBase`.

## 2. Configuración e internacionalización (5 %)

**Requisito:** configuración externalizada y al menos un *feature flag*; i18n/l10n cuando el dominio lo justifique, o justificar por qué no aplica.

### Configuración externalizada

- Todo valor que cambia entre entornos se lee de variables de entorno, con valores por omisión seguros, en [`application.properties`](../Prototipo/src/main/resources/application.properties).
- Hay perfiles por entorno: `local` (H2 con el plan real), `demo` (pruebas), `postgres` y `prod` (nube).
- En la nube, [`render.yaml`](../render.yaml) inyecta la base, el correo y los secretos sin pasos manuales.

### Feature flags

| Flag | Variable | Efecto |
|---|---|---|
| Plazo de matrícula | `APLICAR_PLAZO_MATRICULA` | Activa o desactiva la regla `DentroDelPlazo` sin recompilar. |
| Despliegue gradual (Strangler Fig) | `VERIFICACION_ACADEMICA_PORCENTAJE` (0–100) | Porcentaje de alumnos que van al sistema académico real. Es un *percentage rollout*. |
| Modo de matrícula (en caliente) | Admin → Calendario (`ModoMatricula`) | La coordinación abre o cierra la matrícula sin redesplegar. Con "Según el calendario" abre y cierra sola **a la hora exacta** configurada (por ejemplo, el 19/12 a las 10:00, hora de Lima). |
| Proveedor de correo | `CORREO_PROVEEDOR` (`registro` / `brevo`) | Cambia de implementación de `Notificador` por configuración. |
| Modo del servicio externo simulado | `VERIFICACION_ACADEMICA_MODO`, `…_LATENCIA` | Inyecta fallas y latencia para probar la resiliencia. |

### Internacionalización: decisión justificada

- **i18n (varios idiomas): no aplica.** El sistema sirve solo a la matrícula de la UNI (Lima). Los alumnos, la
  coordinación y los documentos oficiales (constancia, plan de estudios) están en español, y no hay requisito
  de otro idioma. Externalizar todos los textos agregaría costo de mantenimiento sin beneficio para el usuario.
- **l10n (adaptación local): sí aplica, y está implementada.**
  - Las fechas se muestran en español de Perú (`EEEE d 'de' MMMM`, `Locale` es) en [`InicioService`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/InicioService.java) y [`FechaClave`](../Prototipo/src/main/java/pe/uni/seccioncritica/model/FechaClave.java).
  - Todas las reglas de plazo usan la zona `America/Lima`.
  - El horario se exporta en iCalendar con su zona horaria ([`HorarioIcs`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/HorarioIcs.java)).
  - El formato del código de alumno es el de la UNI: 8 dígitos y una letra, por ejemplo `20231324K` ([`CodigoAlumno`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/CodigoAlumno.java)).
- Si más adelante se necesitara otro idioma, el camino es `MessageSource` con `messages_es.properties` y
  `messages_en.properties`. Thymeleaf ya admite `#{...}` sin cambiar la arquitectura.

## 3. API / integración / distribución (10 %)

| Mecanismo | Descripción | Archivo |
|---|---|---|
| Cliente HTTP a un sistema externo | `VerificadorAcademicoHttp` consulta el sistema académico por HTTP, con *timeout*, *circuit breaker* y *retry* (Resilience4j). | [`VerificadorAcademicoHttp.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/VerificadorAcademicoHttp.java) · [`VerificacionAcademicaService.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/VerificacionAcademicaService.java) |
| Enrutamiento simulado/real | `VerificadorEnrutado` reparte el tráfico según el porcentaje configurado. | [`VerificadorEnrutado.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/VerificadorEnrutado.java) |
| API REST externa (correo) | Envío de correos con la API HTTP de Brevo (Render bloquea SMTP). | [`NotificadorBrevo.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/NotificadorBrevo.java) |
| API REST propia | El agente de arqueología expone endpoints JSON con OpenAPI/Swagger (FastAPI). | [`agent/app/main.py`](../agent/app/main.py) · [`schemas.py`](../agent/app/schemas.py) |
| Intercambio de archivos | Exportación CSV (listas de sección), PDF (constancia) e iCalendar (horario). | `AdminController`, `ConstanciaService`, `HorarioIcs` |

**Pruebas:** `StranglerFigVerificacionTest`, `VerificacionAcademicaServiceTest`, `ServicioExternoCaidoTest`, `NotificadorBrevoTest`.

## 4. Contenedorización (5 %)

- **App Java:** [`Prototipo/Dockerfile`](../Prototipo/Dockerfile). Construcción en dos etapas (JDK → JRE), imágenes
  fijadas por *digest*, usuario sin privilegios (`uid 10001`) y JVM ajustada a 512 MB y medida
  ([rendimiento](informes/rendimiento.md)).
- **Base local:** [`Prototipo/compose.yaml`](../Prototipo/compose.yaml) levanta PostgreSQL 17 con *healthcheck*.
- **Agente:** [`agent/Dockerfile`](../agent/Dockerfile) y [`agent/compose.yaml`](../agent/compose.yaml) levantan la API y MLflow, con volúmenes persistentes.
- **Nube:** [`render.yaml`](../render.yaml) construye la imagen y crea PostgreSQL en Render.
- **Prueba de integración:** Testcontainers levanta PostgreSQL real en `MatriculaServicePostgresTest`.

## 5. Observabilidad (10 %)

**Requisito:** logs estructurados y métricas; trazas cuando la arquitectura lo requiera.

| Pilar | Estado | Evidencia |
|---|:---:|---|
| Logs estructurados | ✅ | Más de 40 eventos `clave=valor` (`evento=matricula_confirmada estudianteId=… seccionId=…`, `evento=correo_fallido`, `evento=strangler_fig_verificacion`…), fáciles de filtrar en los logs de Render. Ningún log muestra secretos ni el enlace de activación, y los correos salen enmascarados (`d***@uni.pe`). |
| Salud | ✅ | `/actuator/health` con *probes* `liveness`/`readiness`. Render lo usa como *health check*. |
| Métricas (agente) | ✅ | Latencia, errores, citas y revisión humana por cohortes en MLflow, más *data drift* y *concept drift*: [`observability.py`](../agent/app/observability.py), [`drift.py`](../agent/app/drift.py), [informe](semana-15/observabilidad-drift.md). |
| Métricas (app Java) | ✅ | `/actuator/metrics`, **solo para el administrador**: los anónimos van al login y los alumnos reciben 403. Incluye métricas automáticas (`http.server.requests` con la latencia por URL, `hikaricp.connections.*` del pool, `jvm.*`, `process.*`) y métricas de negocio en [`Metricas.java`](../Prototipo/src/main/java/pe/uni/seccioncritica/service/Metricas.java): `seccioncritica.matricula` (timer por `resultado` y `motivo`, es decir, la regla que rechazó), `seccioncritica.correo` (`enviado`/`fallido`) y `seccioncritica.login.fallido`. Pruebas: `PaginasTest.lasMetricasSoloLasVeElAdministrador` y `laMatriculaPublicaSuMetrica`. |
| Trazas | — | No se requieren: la app es un monolito con una sola base, así que no hay llamadas entre servicios que correlacionar. Si el sistema académico real pasara a ser obligatorio, se agregaría OpenTelemetry. |

## 6. Profiling y rendimiento (10 %)

**Requisito:** *baseline*, profiling/medición, identificación del cuello de botella y optimización.

Informe completo: [**Profiling y rendimiento**](informes/rendimiento.md). Las herramientas están en
[`Prototipo/rendimiento/`](../Prototipo/rendimiento/): un generador de carga, el SQL de datos de carga y un
analizador de JFR.

| Paso | Resultado |
|---|---|
| *Baseline* | Imagen de producción con 1 CPU y 512 MB, 50 alumnos concurrentes: `/oferta` con p50 1,30 s, p95 2,39 s y **34,7 req/s** |
| Profiling | Java Flight Recorder: el **91 % del CPU** de las peticiones se iba en el **render de Thymeleaf** y el 41 % de eso en evaluar SpEL por reflexión. La base de datos no era el cuello de botella. |
| Causa | JVM limitada al compilador C1 (`-XX:TieredStopAtLevel=1`) y SpEL interpretado |
| Optimización | JIT completo (C1 + C2) y `spring.thymeleaf.enable-spring-el-compiler=true`, medidos una variable a la vez |
| Nueva medición | `/oferta` con p95 0,71–0,99 s y **83–105 req/s (×2,4 a ×3)**. Memoria: ~300 MB de 512 MB. |
| Consistencia | Con 50 alumnos disputando la misma sección, nunca hubo sobreventa (matrículas = cupo máximo en las 15 secciones probadas) |

Además: pool de conexiones ajustado a bases gratuitas, `lock_timeout = 5s` y orden fijo de bloqueos contra
interbloqueos (`1b4be6a`; ver [contratos y concurrencia](tecnica/contratos-matricula-y-concurrencia.md)).

## 7. Refactorización (15 %)

**Requisito:** *code smells* identificados y refactorización respaldada por pruebas.

| *Code smell* | Refactorización | Commit | Respaldo |
|---|---|---|---|
| *Switch statements* / condicionales repetidos en las reglas | *Replace Conditional with Polymorphism*: `ReglaMatricula` | `88604fb` | Pruebas por regla + PIT |
| *Long Parameter List* | *Introduce Parameter Object* (`Solicitud`, `ContextoEstudiante`) | `88604fb` | `ReglasMatriculaTestBase` |
| *Long Method* (`ConstanciaService.generar`) | *Extract Method* | `f2d07a8` | Pruebas de constancia |
| Métodos complejos (McCabe > 10) | *Extract Method* guiado por McCabe y el Índice de Mantenibilidad | `5b5e52e` | [`metricas/`](../Prototipo/metricas/) |
| *Primitive Obsession* / *Data Clump* (bloques horarios como `int[]` posicional) | *Replace Array with Object*: record `BloqueValidado` en `AdminService` | `a757c6a` | 12 pruebas de caracterización antes y después |
| Valor fijo en el código (período) | Sacado a la configuración | `a4693e4` | Pruebas de páginas |

Detalle: [informe de las semanas 12 y 13](informes/semanas-12-13-calidad-y-verificacion.md) y [código antes y después](informes/codigo-semanas-12-13.md).

## 8. Mantenimiento (10 %)

**Requisito:** al menos 4 cambios clasificados por tipo de mantenimiento.

| Tipo | Cambio | Commit |
|---|---|---|
| **Correctivo** | Se elimina un interbloqueo posible al asignar una vacante desde la lista de espera. | `1b4be6a` |
| **Correctivo** | Se corrigen las dos alertas altas de CodeQL. | `04972ff` |
| **Correctivo** | El aviso de sesión expirada ya no se repite ni aparece sin motivo. | `b540f70` |
| **Adaptativo** | Migración a PostgreSQL en la nube y correo real por la API de Brevo, porque Render bloquea SMTP. | `aee1bce` |
| **Adaptativo** | Despliegue en Render con Blueprint y `RENDER_EXTERNAL_URL`. | `2464a91` |
| **Adaptativo** | Carga del plan real de Ingeniería de Software y de la oferta de 8.º ciclo. | `9e161e7` |
| **Perfectivo** | Lista de espera, historial, constancia PDF y panel de administración. | `4e7f1ff` |
| **Perfectivo** | La oferta muestra el estado de cada sección. | `748266a` |
| **Perfectivo** | Validación del código de alumno UNI (8 dígitos y una letra). | `2464a91` |
| **Preventivo** | Complejidad ciclomática bajada a menos de 10. | `5b5e52e` |
| **Preventivo** | Puertas de calidad y seguridad en CI (JaCoCo, PIT, SpotBugs, OWASP, CodeQL, Dependabot). | `951deb4` · `67782f4` |
| **Preventivo** | Reingeniería de los bloques horarios con pruebas de regresión. | `a757c6a` |

## 9. Ingeniería reversa (10 %)

**Requisito:** recuperar la arquitectura y las dependencias a partir del código.

- [Ingeniería inversa de SeccionCritica](semana-15/ingenieria-inversa.md): arquitectura recuperada, flujos y
  contratos, límites transaccionales, orden real de los bloqueos y diferencias comprobadas con el contrato
  técnico anterior (`094f1dd`).
- [Análisis de dependencias](tecnica/analisis-dependencias.md) e [informe de OWASP Dependency-Check](informes/semana-14-dependency-check.md).
- Las capas recuperadas se protegen con reglas ejecutables:
  [`ArquitecturaTest.java`](../Prototipo/src/test/java/pe/uni/seccioncritica/arquitectura/ArquitecturaTest.java) (ArchUnit).
- Agente de arqueología de código: responde preguntas sobre el código con citas verificadas (SHA y rango de
  líneas) ([`agent/`](../agent/README.md)).

## 10. Reingeniería / modernización y Legacy (10 %)

**Legacy (análisis y pruebas de caracterización).** Se tomó un componente existente, el registro de bloques
horarios en `AdminService.bloque()`, que dependía de posiciones de arreglo. Primero se fijó su comportamiento
con pruebas de caracterización en
[`FuncionesTest.java`](../Prototipo/src/test/java/pe/uni/seccioncritica/controller/FuncionesTest.java) y
después se modificó. Detalle en [reingeniería](semana-15/reingenieria.md).

**Reingeniería incremental:**

1. **Strangler Fig** sobre la verificación académica, en tres fases controladas por configuración:
   T1 (todo al simulado), T2 (porcentaje al real) y T3 (todo al real). Ver `VerificadorEnrutado` y `StranglerFigVerificacionTest`.
2. **Bloques horarios:** de arreglo posicional a record tipado, con caracterización antes y después y métricas PMD/MI.
3. **Modernización de la plataforma:** de H2 en memoria a PostgreSQL en contenedor y despliegue en la nube
   (Render), sin reiniciar el proyecto.

## 11. Pruebas y evidencia técnica (3 %)

- **Java:** 181 pruebas ejecutadas por `mvn verify` (unitarias, integración con Testcontainers/PostgreSQL, web con MockMvc y ArchUnit), 0 fallos.
  JaCoCo con mínimo de líneas ≥ 85 % y ramas ≥ 75 %, y pruebas de mutación con PIT.
- **Agente (Python):** 36 pruebas (`agent/tests/`).
- **CI:** [`ci.yml`](../.github/workflows/ci.yml), [`agent-ci.yml`](../.github/workflows/agent-ci.yml) y [`codeql.yml`](../.github/workflows/codeql.yml), todos en verde en `2464a91`.
- **Prueba de humo del despliegue (2026-12-18):** imagen de producción con PostgreSQL 17. Se comprobaron el
  *health* `UP`, la creación del admin, los 88 cursos cargados, la validación del código de alumno (válidos e
  inválidos), la activación por enlace de un solo uso, el inicio de sesión y el bloqueo del panel admin para
  alumnos (403).
- Evidencias previas: [`docs/evidencias/`](evidencias/).

## 12. Documentación y calidad del código (2 %)

- README de [raíz](../README.md), del [prototipo](../Prototipo/README.md) y del [agente](../agent/README.md).
- Índice de documentación: [`docs/README.md`](README.md).
- Calidad automatizada: SonarCloud, SpotBugs + FindSecBugs, PMD/McCabe, Índice de Mantenibilidad y OWASP Dependency-Check.

---

## Cómo mostrarlo en la exposición

1. **Estados y tablas:** abrir `ReglasMatricula` y luego la oferta, donde cada sección muestra su `EstadoSeccion`.
2. **Feature flag:** Admin → Calendario → cambiar el modo a "Cerrada" y ver cómo la oferta lo refleja al instante.
3. **Métricas:** como admin, abrir `/actuator/metrics/seccioncritica.matricula` y `/actuator/metrics/http.server.requests?tag=uri:/oferta`.
4. **Rendimiento:** la tabla antes y después de [rendimiento](informes/rendimiento.md).
5. **Reingeniería:** las fases T1, T2 y T3 del Strangler Fig con `VERIFICACION_ACADEMICA_PORCENTAJE`.
