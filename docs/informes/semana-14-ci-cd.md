# Semana 14: CI, entrega y puertas de calidad

## Objetivo y estado

Se amplía el CI del sistema de matrícula con análisis local de bytecode, auditoría de dependencias, comparación de cobertura con el commit base y preparación de un JAR para entrega. La publicación es un artefacto de Actions; no hay despliegue automático.

Antes del cambio, `main` estaba en `c1afc139636123d836a51b6c20d327080831065f`. Ya existían Java 21, Maven Wrapper 3.9.11, Spring Boot 4.1.0, JaCoCo 0.8.13 (mínimos 85 % líneas y 75 % ramas), ArchUnit 1.4.1, PIT 1.30.2, Sonar Maven 5.8.0.7211 y Dependency-Check 12.1.0 bajo demanda. El CI ejecutaba `verify` y SonarCloud cuando había token. La arquitectura comprende controladores, servicios, repositorios y modelo; ArchUnit comprueba sus límites.

## Pipeline

```mermaid
flowchart TD
    A[Checkout y Java 21] --> B[Verify del commit base]
    B --> C[Verify candidato: pruebas, H2, PostgreSQL, ArchUnit y JaCoCo]
    C --> D[Comparar cobertura real]
    D --> E[SpotBugs y Find Security Bugs]
    E --> K[Prueba controlada CVSS]
    K --> F[SonarCloud si hay token confiable]
    F --> G[Seguridad producción CVSS 7]
    G --> M[Reporte completo sin supresiones]
    M --> L[Puerta completa CVSS 7]
    L --> H[Comprobar arranque y health]
    H --> I[Publicar JAR y SHA-256]
    B -. fallo .-> J[Publicar reportes disponibles]
    C -. fallo .-> J
    D -. fallo .-> J
    E -. fallo .-> J
    G -. fallo .-> J
```

Las puertas de pruebas, arquitectura, umbrales JaCoCo, comparación, SpotBugs y Dependency-Check son obligatorias. SonarCloud es adicional cuando se dispone de `SONAR_TOKEN` en un contexto confiable; si se ejecuta, su Quality Gate también es obligatorio. No se entregan secretos a PR externos. Los reportes se intentan publicar aun si falla un paso. El JAR se publica únicamente si todos los pasos anteriores y el arranque pasan.

Para PR, la base es el ancestro común entre el SHA de la rama destino y el candidato; en push se usa el SHA anterior y en ejecución manual el padre. Ambos ejecutan `clean verify` con Java 21 y las pruebas de su respectivo commit. Si falta el commit o el XML, falla explícitamente. Se comparan los contadores globales de líneas y ramas mediante multiplicación entera, sin redondeo; cualquier disminución falla. Cambios futuros a la instrumentación o a la selección de pruebas deben evaluarse especialmente, pues pueden alterar la comparabilidad.

SpotBugs 4.10.4.0 con Find Security Bugs 1.14.0 analiza con esfuerzo máximo y falla ante hallazgos de prioridad alta o media. Hay seis exclusiones individuales justificadas en `Prototipo/config/spotbugs-exclusiones.xml`. Dependency-Check 12.2.2 analiza también dependencias de pruebas, produce HTML y JSON y falla a partir de CVSS 7. La base NVD y el servicio SonarCloud dependen de acceso externo. La caché de NVD acelera ejecuciones posteriores, pero no sustituye su actualización. El job verifica que Docker esté disponible y dispone de 90 minutos; la descarga inicial sin clave puede superar ese tiempo.

## Evidencia local y pendientes

En Windows con Java 21.0.12.1, la primera línea base ejecutó `mvnw.cmd -B -ntp verify`: 111 pruebas, 0 fallos, 0 errores y 18 omitidas porque Docker no estaba disponible dentro del sandbox. Después se volvió a generar desde el commit inicial, con acceso a Docker: 111 pruebas, sin fallos ni omisiones, incluidas 18 de PostgreSQL y cinco de ArchUnit. JaCoCo registró 1.140/1.201 líneas (94,9209 %) y 340/420 ramas (80,9524 %). Esa segunda medición es la base usada en la comparación final.

El comparador pasó cuatro pruebas: igualdad/mejora, regresión de ramas, regresión pequeña de líneas y base inválida o ausente. Las cifras de esas pruebas son datos controlados. En la verificación final el candidato alcanzó 1.159/1.220 líneas (95,0000 %) y 356/438 ramas (81,2785 %); ambas métricas superan la base real conservada.

Una prueba JUnit temporal que llamaba a `fail` produjo salida 1 y se eliminó. La configuración del workflow condiciona la publicación del JAR al éxito de los pasos previos; esto no sustituye una ejecución real de Actions.

La verificación previa pasó 116 pruebas sin omisiones, incluidas 18 de PostgreSQL y cinco de arquitectura. SpotBugs finalizó con cero hallazgos no excluidos y cero errores. La prueba aislada llama a Dependency-Check 12.2.2 con datos ficticios: 6,9 pasa y 7,0 y 7,1 producen `MojoFailureException`. Después, el usuario ejecutó el escaneo real: el resultado inicial y la remediación están registrados al final de este informe. El workflow remoto ejecutado sobre `main` falló en seguridad; el resultado de SonarCloud depende del token configurado.

## Incidente de NVD y actualización a 12.2.2

Con 12.1.0 se comunicaron errores al procesar `CVE-2026-6785` y `CVE-2026-6786`: una URL excedía la columna `URL` de 1.000 caracteres; también se recibió HTTP 524 de NVD. Estos errores describen la actualización de la base y no confirman vulnerabilidades en las dependencias del proyecto. El [incidente 8466](https://github.com/dependency-check/DependencyCheck/issues/8466) y el [registro de cambios de 12.2.2](https://github.com/dependency-check/DependencyCheck/blob/main/CHANGELOG.md) documentan la ampliación de la columna y el cambio del esquema.

El POM principal, la dependencia de la prueba aislada y la clave de caché de Actions se actualizaron a 12.2.2. El nuevo directorio local predeterminado es `${user.home}/.m2/seccioncritica-dependency-check-12.2.2`; no se borra ni reutiliza la base de 12.1.0. Actions usa el mismo directorio y un prefijo de caché específico de 12.2.2, sin recuperar el prefijo anterior. Para otra ejecución después de una descarga fallida puede elegirse un directorio nuevo con `-Ddependency-check.dataDirectory=...`, sin borrar los datos existentes. Las bases externas necesitarían las migraciones del proveedor; no se utiliza una en este proyecto.

La configuración mantiene `failOnError=true`, CVSS 7 y la clave obtenida solo desde `NVD_API_KEY`. `nvdMaxRetryCount=10` explicita el valor predeterminado. En el [cliente NVD 9.0.5 utilizado por esta versión](https://github.com/jeremylong/open-vulnerability-clients/blob/v9.0.5/src/main/java/io/github/jeremylong/openvulnerability/client/nvd/NvdApiRetryStrategy.java) la estrategia HTTP enumera 429, 502, 503 y 504, pero no 524: no se garantiza reintento automático de 524. El cliente usa tiempos de conexión y socket de un minuto; el límite general del job es 90 minutos. Ante un 524, esperar y repetir el escaneo con una base nueva; si persiste, la puerta permanece fallida. No se aumentan tiempos ni se omiten errores como solución artificial.

La regresión posterior a la actualización pasó 116 pruebas, SpotBugs, cuatro pruebas del comparador y la comparación real de cobertura. La prueba CVSS de 12.2.2 pasó sus tres casos y comprueba que la versión cargada coincide con el POM principal. Posteriormente, el usuario completó una descarga NVD real y obtuvo los reportes descritos en «Escaneo real y remediación de dependencias».

## Inventario de SpotBugs inicial

Las líneas corresponden al reporte inicial. La prioridad P1 es alta y P2 media. Cada entrada enumera las alertas concretas de la clase y su resolución; dos reglas separadas sobre un campo cuentan como dos alertas.

| Regla, clase y línea inicial | Elementos afectados | Clasificación y resolución |
|---|---|---|
| `MS_MUTABLE_ARRAY`, `BloqueHorario:5`, P1 | `DIAS` (1) | Exposición real de array público; lista inmutable. |
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2`, `CursoOferta:5`, P2 | `secciones`, acceso y constructor (2) | Lista mutable compartida; copia inmutable. |
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2`, `Inicio:11`, P2 | `cursos`, `clasesHoy`, `avisos`, `calendario`, `recientes`, acceso y constructor (10) | Listas de vista compartidas; copias inmutables. |
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2`, `SeccionOferta:12`, P2 | `sesiones`, acceso y constructor (2) | Lista mutable compartida; copia inmutable. |
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2`, `ContextoEstudiante:16`, P2 | `aprobados`, `inscripcionPorCurso`, `agenda`, acceso y constructor (6) | Contexto de reglas compartido; copias inmutables. Las reglas solo consultan estos datos. |
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2`, `Solicitud:14`, P2 | `sesiones`, acceso y constructor (2) | Lista mutable compartida; copia inmutable. |
| `EQ_DOESNT_OVERRIDE_EQUALS`, `AdministradorSesion:1`, P2 | Igualdad heredada (1) | Falso positivo de diseño: se conserva igualdad por usuario de Spring Security. Exclusión de esta clase y regla. |
| `EQ_DOESNT_OVERRIDE_EQUALS`, `UsuarioSesion:1`, P2 | Igualdad heredada (1) | Mismo contrato de Spring Security; exclusión de esta clase y regla. |
| `HRS_REQUEST_PARAMETER_TO_HTTP_HEADER`, `SesionVencida:28`, P2 | `onInvalidSessionDetected` (1) | Consulta sin validar en cabecera; ahora solo se conserva con caracteres seguros. Prueba de CR/LF. |
| `UNVALIDATED_REDIRECT`, `SesionVencida:28`, P2 | `onInvalidSessionDetected` (1) | La ruta solo puede ser una de cuatro rutas locales o `/login`; la consulta no contiene controles y el contexto lo fija el contenedor. La alerta restante se excluye únicamente en este método; pruebas de ruta externa y token. |
| `CRLF_INJECTION_LOGS`, `AdminService:82`, P2 | `cambiarCupo` (1) | Falso positivo: se registran `long`, `Integer` y lista de `Long`, no cadenas del usuario. Exclusión solo en este método. |
| `CT_CONSTRUCTOR_THROW`, `VerificadorEnrutado:33`, P2 | Constructor Spring (1) | Riesgo de finalización por subclase; clase `final`, sin cambiar validación. |
| `CT_CONSTRUCTOR_THROW`, `VerificadorEnrutado:41`, P2 | Constructor de reglas (1) | Misma causa y corrección mediante `final`. |
| `EI_EXPOSE_REP` y `EI_EXPOSE_REP2`, `Impedimento:10`, P2 | `excepcion`, acceso y constructor (2) | Referencia intencional: la regla entrega y lanza la excepción concreta, preservando subtipo y mensaje. Exclusiones limitadas al campo y métodos afectados. |

La expresión regular añadida inicialmente para validar la consulta provocó una nueva alerta `REDOS`; se sustituyó por una comprobación lineal de caracteres. No se modificaron versiones de dependencias de producción.

## Estado de los escenarios

| Escenario | Resultado y alcance |
|---|---|
| Compilación, pruebas y arquitectura | Ejecutado: 116 pruebas aprobadas, ninguna omitida; `clean verify` terminó con salida 0. |
| Fail-Fast de prueba | Ejecutado en la iteración anterior: prueba temporal fallida, salida 1 y archivo restaurado. |
| Regresión de cobertura | Ejecutado con datos controlados en cuatro pruebas y con XML reales de base y candidato; comparación final aprobada. |
| SpotBugs | Ejecutado: salida 0 con seis exclusiones individuales documentadas. |
| CVSS | La prueba controlada del plugin pasa en 6,9 y falla en 7,0 y 7,1. El segundo escaneo real falló con tres CVE en dependencias de pruebas. |
| Artefacto | Ejecutado localmente: JAR Spring Boot 1.0.0, perfil `demo`, health `UP`, proceso detenido y SHA-256 calculado. |
| Bloqueo de entrega | La ejecución 15 de Actions falló en la puerta completa y omitió la preparación y publicación del JAR. |

## Reproducción

Desde la raíz, con Python 3 y Docker disponibles:

```powershell
Set-Location Prototipo
.\mvnw.cmd -B -ntp clean verify
.\mvnw.cmd -B -ntp spotbugs:check
# En la sesión que ya tiene NVD_API_KEY se reutiliza la base NVD completada.
.\mvnw.cmd -B -ntp org.owasp:dependency-check-maven:check
Set-Location ..
.\Prototipo\mvnw.cmd -B -ntp -f scripts/cvss-policy/pom.xml test
python -m unittest discover -s scripts -v
python scripts/coverage_gate.py RUTA_BASE/jacoco.xml Prototipo/target/site/jacoco/jacoco.xml
```

La base se obtiene ejecutando `clean verify` en un checkout separado del commit base con la misma versión de Java y Docker. No se deben usar porcentajes manuales como base. JaCoCo escribe en `Prototipo/target/site/jacoco/`, Surefire en `target/surefire-reports/`, SpotBugs en `target/spotbugsXml.xml` y Dependency-Check en `target/dependency-check-report.html` y `.json`.

## Configuración del equipo

Para acelerar NVD, solicitar una clave al servicio NVD y guardarla en GitHub en Settings → Secrets and variables → Actions, como secret `NVD_API_KEY`; el workflow la entrega al escáner sin incluir su valor en argumentos. `SONAR_TOKEN` habilita SonarCloud en contextos confiables. En PowerShell local, definir `$env:NVD_API_KEY` en la sesión sin registrar su valor. La primera descarga NVD puede ser larga; un fallo de descarga falla el escaneo obligatorio. Configurar en las reglas de protección de `main` el check **Puertas de calidad y entrega** como obligatorio: abarca todas las puertas y la entrega. Un job rojo por sí solo no impide el merge si no existe esa protección. Mantener ramas cortas, cambios pequeños, PR revisados e integración frecuente con `main`; el equipo decide las reglas remotas.

## Escaneo real y remediación de dependencias

El escaneo real inicial con Dependency-Check 12.2.2 produjo HTML y JSON el 4 de diciembre de 2026. Según la ejecución comunicada, descargó 438.645 registros y procesó 220 lotes en 4 minutos y 21 segundos; terminó con `BUILD FAILURE` y 33 identificadores con CVSS ≥ 7, máximo 9,8. Se inspeccionaron ambos reportes y se copiaron a `target/semana14/evidencia-escaneo-inicial/` antes de `clean`; esa carpeta está ignorada por Git. Las puntuaciones de la tabla siguiente son las del reporte, no necesariamente la severidad evaluada por cada fabricante. La coincidencia de un producto en el escáner no demuestra que se cumplan las condiciones de explotación.

| Dependencia | Inicial | Candidato | Origen y motivo |
|---|---:|---:|---|
| Spring Boot | 4.1.0 | 4.1.3 | Actualización de mantenimiento coordinada por el [BOM oficial](https://spring.io/blog/2026/11/20/spring-boot-4-1-3-available-now/). |
| Spring Framework | 7.0.8 | 7.0.11 | Transitiva `compile`, administrada por Boot. Los avisos enlazados indican corrección 7.0.9; muchos requieren WebFlux, RSocket, SSE o SpEL controlado por usuario, condiciones no demostradas en el código. |
| Spring Security | 7.1.0 | 7.1.3 | Transitiva `compile`, administrada por Boot; los tres avisos iniciales se corrigen desde 7.1.1. No se encontró configuración DPoP, WebAuthn ni LDAP integrado en el proyecto. |
| Tomcat Embed Core | 11.0.22 | 11.0.27 | Transitiva `compile`, administrada por Boot; los avisos iniciales se corrigen en 11.0.23, 11.0.24 o 11.0.25 según el [historial oficial](https://tomcat.apache.org/security-11.html). La aplicación usa Tomcat, pero la explotación depende de cada función y configuración. |
| PostgreSQL JDBC | 42.7.11 | 42.7.15 | Dependencia directa `runtime`. 42.7.12 corrige el hallazgo inicial de channel binding; se elige 42.7.15 porque [corrige avisos posteriores](https://jdbc.postgresql.org/changelogs/2026-11-23-42.7.15-release/) presentes en versiones hasta 42.7.14. La condición inicial requiere `channelBinding=require` y determinadas circunstancias TLS; no se ha demostrado en el proyecto. |
| Log4j API | 2.25.4 | 2.25.5 | Transitiva `compile`, administrada por Boot. [CVE-2026-49844](https://logging.apache.org/security.html#CVE-2026-49844) se corrige en 2.25.5; exige `MapMessage` con valores no finitos y un layout de JSON, uso no encontrado en el proyecto. |
| HttpClient / HttpCore en `docker-java-transport-zerodep` | 5.5.1 / 5.3.6 | Sin cambio | Testcontainers 2.0.5 los incluye sombreados y reubicados en el JAR 3.7.1, alcance `test`; no van en el JAR de aplicación. HttpClient corrige el aviso desde 5.6.4 y HttpCore desde 5.4.3, pero agregar esos artefactos no reemplaza las clases incorporadas. [Testcontainers identifica el problema y la falta de una versión liberada del transporte](https://github.com/testcontainers/testcontainers-java/issues/11973). El mantenedor indica que CVE-2026-54428 no es explotable en tc-java; esa afirmación no demuestra la inaplicabilidad de los otros dos. La puerta sigue activa y estos hallazgos pueden seguir bloqueándola. |

Los DLL detectados por el reporte son `attach_hotspot_windows.dll` en Byte Buddy, `jnidispatch.dll` en JNA y `brotli.dll` en Brotli4j. Están dentro de JAR de dependencias Java; se inspeccionaron las seis variantes PE y todas tienen directorio CLR vacío. No hay proyectos .NET en el repositorio. Por ello se deshabilita solo `assemblyAnalyzerEnabled`, que requiere dotnet para analizar ensamblados .NET; NVD y los demás analizadores permanecen activos. El analizador Sonatype OSS Index se desactivó en el escaneo inicial por falta de credenciales; no se configuró un servicio adicional. Es una limitación de fuentes, no evidencia de ausencia de vulnerabilidades.

La verificación posterior ejecutó 116 pruebas sin omisiones, incluidas 18 de PostgreSQL; `clean verify` y SpotBugs terminaron correctamente. JaCoCo registró 1.159/1.220 líneas (95 %) y 356/438 ramas (81,2785 %); el comparador contra la base aprobó. Las tres pruebas de política CVSS y las cuatro del comparador pasaron. En esa ronda el JAR arrancó con `demo`, devolvió `UP` y se detuvo; SHA-256 de ese JAR: `C24AB6AAAD71C0F44D84F8FF878DDAE0C1D3016719F44CB489B30C37820C15B7`.

El segundo escaneo real terminó con tres CVE bloqueantes en la dependencia de pruebas. La clave de la sesión del usuario no está disponible en el proceso de esta verificación; para repetir el análisis completo desde esa sesión y reutilizar la base NVD:

```powershell
Set-Location C:\SeccionCritica\Prototipo
.\mvnw.cmd -B -ntp org.owasp:dependency-check-maven:check
$LASTEXITCODE
```

Los reportes de esta nueva ejecución se escriben en `target/dependency-check-report.html` y `.json`; los iniciales permanecen en la carpeta de evidencia. El resultado inicial demuestra que el pipeline identifica dependencias con avisos de seguridad aunque las pruebas funcionales aprueben; solo el nuevo reporte podrá confirmar cuáles quedan tras la actualización.

### Identificadores que bloquearon el escaneo inicial

La columna «corregida desde» usa la versión publicada en la línea relevante; «por confirmar» indica que no se ha demostrado la condición de explotación ni el resultado del nuevo escaneo. Las dependencias de Spring y Tomcat son transitivas `compile`; pgJDBC es directa `runtime`; las incorporadas en zerodep son transitivas sombreadas `test`.

| CVE | Componente inicial | CVSS del reporte | Corregida desde | Aplicabilidad | Aviso oficial |
|---|---|---:|---|---|---|
| CVE-2026-71290 | HttpClient 5.5.1 (test, sombreado) | 9.1 (3) | 5.6.4 | Testcontainers; explotabilidad sin confirmar | [Aviso](https://lists.apache.org/thread/bhf7g2zwpom2ohvwjjjlonc93br2s8vq) |
| CVE-2026-54399 | HttpCore 5.3.6 (test, sombreado) | 7.5 (3) | 5.4.3 | Testcontainers; explotabilidad sin confirmar | [Aviso](https://lists.apache.org/thread/zmxh1pl2zohov5ntdh4lt85gfrlchgpy) |
| CVE-2026-54428 | HttpCore 5.3.6 (test, sombreado) | 7.5 (3) | 5.4.3 | Testcontainers; explotabilidad sin confirmar | [Aviso](https://lists.apache.org/thread/5zjp8vczvxq19pw2rvhs21q446bhl0sd) |
| CVE-2026-54291 | pgJDBC 42.7.11 (runtime, directa) | 8.2 (4) | 42.7.12 | Condiciones TLS y channel binding no demostradas | [Aviso](https://github.com/pgjdbc/pgjdbc/security/advisories/GHSA-j92g-9f8w-j867) |
| CVE-2026-47884 | Spring Framework 7.0.8 (compile, transitiva) | 9.8 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47884/) |
| CVE-2026-47890 | Spring Framework 7.0.8 (compile, transitiva) | 9.8 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47890/) |
| CVE-2026-47891 | Spring Framework 7.0.8 (compile, transitiva) | 9.8 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47891/) |
| CVE-2026-47892 | Spring Framework 7.0.8 (compile, transitiva) | 9.8 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47892/) |
| CVE-2026-59313 | Spring Framework 7.0.8 (compile, transitiva) | 9.8 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59313/) |
| CVE-2026-59283 | Spring Framework 7.0.8 (compile, transitiva) | 9.1 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59283/) |
| CVE-2026-47885 | Spring Framework 7.0.8 (compile, transitiva) | 7.5 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47885/) |
| CVE-2026-47886 | Spring Framework 7.0.8 (compile, transitiva) | 7.5 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47886/) |
| CVE-2026-47888 | Spring Framework 7.0.8 (compile, transitiva) | 7.5 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47888/) |
| CVE-2026-47889 | Spring Framework 7.0.8 (compile, transitiva) | 7.5 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47889/) |
| CVE-2026-47893 | Spring Framework 7.0.8 (compile, transitiva) | 7.5 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47893/) |
| CVE-2026-59282 | Spring Framework 7.0.8 (compile, transitiva) | 7.5 (3) | 7.0.9 | Condiciones especificas no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59282/) |
| CVE-2026-59270 | Spring Security 7.1.0 (compile, transitiva) | 9.1 (3) | 7.1.1 | No se encontro LDAP integrado, DPoP ni WebAuthn | [Aviso](https://spring.io/security/cve-2026-59270/) |
| CVE-2026-41707 | Spring Security 7.1.0 (compile, transitiva) | 7.4 (3) | 7.1.1 | No se encontro LDAP integrado, DPoP ni WebAuthn | [Aviso](https://spring.io/security/cve-2026-41707/) |
| CVE-2026-47841 | Spring Security 7.1.0 (compile, transitiva) | 7.4 (3) | 7.1.1 | No se encontro LDAP integrado, DPoP ni WebAuthn | [Aviso](https://spring.io/security/cve-2026-47841/) |
| CVE-2026-65637 | Tomcat 11.0.22 (compile, transitiva) | 9.8 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-65637) |
| CVE-2026-65905 | Tomcat 11.0.22 (compile, transitiva) | 9.8 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-65905) |
| CVE-2026-53434 | Tomcat 11.0.22 (compile, transitiva) | 9.1 (3) | 11.0.23 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-53434) |
| CVE-2026-55276 | Tomcat 11.0.22 (compile, transitiva) | 9.1 (3) | 11.0.23 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-55276) |
| CVE-2026-59083 | Tomcat 11.0.22 (compile, transitiva) | 9.1 (3) | 11.0.24 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-59083) |
| CVE-2026-59084 | Tomcat 11.0.22 (compile, transitiva) | 9.1 (3) | 11.0.24 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-59084) |
| CVE-2026-65182 | Tomcat 11.0.22 (compile, transitiva) | 9.1 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-65182) |
| CVE-2026-68525 | Tomcat 11.0.22 (compile, transitiva) | 9.1 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-68525) |
| CVE-2026-65183 | Tomcat 11.0.22 (compile, transitiva) | 8.1 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-65183) |
| CVE-2026-66422 | Tomcat 11.0.22 (compile, transitiva) | 8.1 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-66422) |
| CVE-2026-68569 | Tomcat 11.0.22 (compile, transitiva) | 8.1 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-68569) |
| CVE-2026-65927 | Tomcat 11.0.22 (compile, transitiva) | 7.5 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-65927) |
| CVE-2026-68763 | Tomcat 11.0.22 (compile, transitiva) | 7.5 (3) | 11.0.25 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-68763) |
| CVE-2026-53404 | Tomcat 11.0.22 (compile, transitiva) | 7.3 (3) | 11.0.23 | Tomcat presente; condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-53404) |

### Otros hallazgos del reporte inicial (CVSS inferior a 7)

| CVE | Componente inicial | CVSS del reporte | Corregida desde | Aplicabilidad | Aviso oficial |
|---|---|---:|---|---|---|
| CVE-2026-64607 | HttpClient 5.5.1 (test, sombreado) | 5.3 (3) | 5.6.3 | Testcontainers; no demostrado | [Aviso](https://lists.apache.org/thread/qqfzo3fqcdk4l5496vz95ppvl4ty511q) |
| CVE-2026-49844 | Log4j API 2.25.4 (compile, transitiva) | 6.3 (4) | 2.25.5 | MapMessage JSON no encontrado | [Aviso](https://logging.apache.org/security.html#CVE-2026-49844) |
| CVE-2026-47883 | Spring Framework 7.0.8 (compile, transitiva) | 6.1 (3) | 7.0.9 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47883/) |
| CVE-2026-47887 | Spring Framework 7.0.8 (compile, transitiva) | 6.1 (3) | 7.0.9 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47887/) |
| CVE-2026-59281 | Spring Framework 7.0.8 (compile, transitiva) | 6.1 (3) | 7.0.9 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59281/) |
| CVE-2026-59280 | Spring Framework 7.0.8 (compile, transitiva) | 4.3 (3) | 7.0.9 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59280/) |
| CVE-2026-59314 | Spring Framework 7.0.8 (compile, transitiva) | 3.7 (3) | 7.0.9 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59314/) |
| CVE-2026-47842 | Spring Security 7.1.0 (compile, transitiva) | 6.5 (3) | 7.1.1 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47842/) |
| CVE-2026-47877 | Spring Security 7.1.0 (compile, transitiva) | 6.1 (3) | 7.1.1 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-47877/) |
| CVE-2026-59276 | Spring Security 7.1.0 (compile, transitiva) | 5.9 (3) | 7.1.1 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59276/) |
| CVE-2026-59277 | Spring Security 7.1.0 (compile, transitiva) | 5.3 (3) | 7.1.1 | Condiciones no demostradas; ver aviso | [Aviso](https://spring.io/security/cve-2026-59277/) |
| CVE-2026-73180 | Tomcat 11.0.22 (compile, transitiva) | 6.8 (3) | 11.0.25 | Condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-73180) |
| CVE-2026-55955 | Tomcat 11.0.22 (compile, transitiva) | 6.5 (3) | 11.0.23 | Condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-55955) |
| CVE-2026-55956 | Tomcat 11.0.22 (compile, transitiva) | 6.5 (3) | 11.0.23 | Condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-55956) |
| CVE-2026-50229 | Tomcat 11.0.22 (compile, transitiva) | 6.1 (3) | 11.0.23 | Condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-50229) |
| CVE-2026-66299 | Tomcat 11.0.22 (compile, transitiva) | 5.3 (3) | 11.0.25 | Condiciones especificas por verificar | [Aviso](https://tomcat.apache.org/security-11.html#CVE-2026-66299) |

## Segundo escaneo y propuesta de aceptación de riesgo

El segundo escaneo real del 4 de diciembre de 2026, comunicado como completado a las 17:36:33 en 20,010 segundos con la base NVD reutilizada, volvió a fallar. Su JSON confirma tres CVE ≥ 7 y ningún hallazgo en los demás componentes: 33 → 3, una reducción de 90,91 %. También identifica CVE-2026-64607, puntuación 5,3. Los reportes se preservaron en `target/semana14/evidencia-escaneo-segundo/`, fuera de Git. Las coincidencias restantes son `CVE-2026-71290` (9,1) para HttpClient 5.5.1 y `CVE-2026-54399` y `CVE-2026-54428` (7,5 cada uno) para HttpCore 5.3.6, dentro de `docker-java-transport-zerodep` 3.7.1, transitivo `test` de Testcontainers 2.0.5. El árbol y el JAR ejecutable confirman que ese transporte no está en el artefacto de producción.

La última versión publicada verificada de Testcontainers es [2.0.5](https://github.com/testcontainers/testcontainers-java/releases); la actualización del transporte sigue en el [PR 2669](https://github.com/docker-java/docker-java/pull/2669) y el [incidente 11973](https://github.com/testcontainers/testcontainers-java/issues/11973) sigue abierto. No se encontró un artefacto corregido publicado y compatible. La ausencia en el JAR no elimina el riesgo para CI: tráfico hacia un daemon Docker remoto no confiable podría verse afectado por problemas de TLS o por respuestas HTTP maliciosas. El mantenedor indica que CVE-2026-54428 no es explotable en Testcontainers; no se extrapola esa conclusión a los otros avisos.

Hay dos puertas obligatorias, ambas con CVSS 7 y `failOnError=true`: producción excluye alcance `test` y la puerta completa lo incluye. Una ejecución intermedia genera `target/security-completo/` sin supresiones, aun si falla producción. Esa ejecución es solo para reporte: el perfil `seguridad-reporte` fija 11 para que los CVE no interrumpan la generación; los errores técnicos siguen fallando. No sustituye la puerta completa, que se ejecuta después con CVSS 7 y guarda su propio reporte en `target/security-puerta-test/`. Producción guarda sus reportes en `target/security-produccion/`. Cualquier fallo obligatorio mantiene el job fallido y bloquea la entrega; no se usa `continue-on-error`. La ejecución 15 de Actions aprobó producción y el reporte completo, falló en la puerta completa y omitió el JAR.

Un integrante del proyecto autorizó temporalmente `Prototipo/config/propuesta-supresiones-test.xml`; no se atribuye aprobación unánime al equipo. El workflow selecciona el perfil `seguridad-test-aprobada` únicamente en la puerta completa. La excepción cubre tres CVE y los SHA-1 concretos autorizados; vence el 3 de enero de 2027 a las 00:00 UTC (2 de enero a las 19:00 en Lima). Se debe retirar al disponer de un transporte corregido, al cambiar el componente o SHA, o al vencer; no cubre componentes o CVE adicionales.

La primera verificación local del perfil falló porque `httpcore5-h2:5.3.6`, contenido en el mismo JAR de pruebas y con SHA-1 distinto, también presenta CVE-2026-54399 y CVE-2026-54428. Un integrante autorizó temporalmente la excepción de los tres CVE conocidos de Testcontainers; se añadieron dos reglas específicas para ese módulo y esos mismos CVE, sin incluir identificadores adicionales ni dependencias de producción.

Se comprobaron localmente con la base NVD existente y `autoUpdate=false`: producción aprobó sin CVE ≥ 7; el análisis completo falló con los tres conocidos. En un proyecto temporal bajo `target`, HttpCore 5.3.6 como dependencia `compile` bloqueó la puerta de producción y como `test` bloqueó la completa; no se incorporó al proyecto principal. Una copia temporal vencida de la propuesta produjo tres mensajes de expiración y dejó los tres CVE bloqueantes. Una base de prueba vacía y actualizaciones desactivadas produjo `NoDataException` y salida 1. Las pruebas de configuración comprueban el umbral, `failOnError` y que el perfil autorizado se aplica solo a la puerta completa. Las pruebas aisladas de CVSS se mantienen aprobadas.

La ronda definitiva mantuvo 116 pruebas, SpotBugs, tres pruebas CVSS y siete pruebas Python aprobadas; la cobertura conservó 95 % de líneas y 81,2785 % de ramas. `actionlint` y `git diff --check` pasaron. Con la base NVD existente y sin actualizarla, producción terminó con salida 0 y cero hallazgos; el reporte íntegro terminó con salida 0 y conservó los cuatro CVE; la puerta completa terminó con salida 1 por los tres de CVSS ≥ 7, como se esperaba. El JAR de la compilación definitiva tiene SHA-256 `CE605DD700A9446EF07AA2C9FE62F0646683FCD912C524901638A2B63DCFA6AD`.

La excepción autorizada está activada únicamente en la puerta completa. Tras ajustar las dos coincidencias de `httpcore5-h2`, el perfil aprobó localmente con la base NVD existente y `autoUpdate=false`; permanece el aviso no bloqueante CVE-2026-64607. El reporte íntegro no utiliza la excepción. El resultado con datos NVD actualizados y la ejecución remota de este ajuste permanecen pendientes.

En la validación local anterior al ajuste de `httpcore5-h2`: 116 pruebas, SpotBugs, siete pruebas de scripts, tres pruebas CVSS, comparación de cobertura y actionlint aprobaron. La puerta de producción aprobó con la base NVD existente; la primera ejecución de la puerta completa con el perfil autorizado falló por `httpcore5-h2`. El JAR arrancó en `demo` y respondió `UP`; SHA-256 `84C32E2BE70227ECFEFEBF2D2A80674DD43FA102DB53C116C95CFEE203D55A36`.
