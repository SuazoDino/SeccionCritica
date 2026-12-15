# OWASP Dependency-Check en Sección Crítica — Semana 14

**SW707 Construcción de Software II · Universidad Nacional de Ingeniería (FIIS)**
**Integrantes:** Suazo Zanabria Dino · Chavez Oliva Carlos

Este documento explica la **puerta de seguridad de dependencias** del pipeline: qué problema resuelve, el **código real** que la implementa (antes y después) y la **evidencia en GitHub** de que funcionó. El informe técnico completo de la semana está en [`semana-14-ci-cd.md`](semana-14-ci-cd.md).

---

## 1. El problema

Sección Crítica es, en su mayor parte, **código de terceros**: Spring Boot trae Spring Framework, Spring Security, Tomcat, Log4j y el driver de PostgreSQL, casi todos como **dependencias transitivas** (llegan "colgadas" de otras).

- Si una de esas librerías tiene una vulnerabilidad conocida, **el sistema también la tiene**, aunque el código propio sea correcto.
- Las **116 pruebas pasaban** y aun así el sistema tenía vulnerabilidades críticas: ninguna prueba funcional lo detecta.
- Es el riesgo **A06 del OWASP Top 10: Componentes vulnerables y desactualizados**.

## 2. La herramienta

**OWASP Dependency-Check** es una herramienta de **SCA (Software Composition Analysis)**: revisa las librerías de terceros, no el código propio (eso lo hace SpotBugs, que es SAST).

1. **Inventario:** recorre todas las dependencias (directas, transitivas y de pruebas).
2. **Identificación:** asigna a cada JAR su producto, fabricante y versión.
3. **Cruce con la NVD:** compara contra la *National Vulnerability Database* del NIST (438.645 registros).
4. **Reporte:** genera HTML y JSON con cada **CVE**, su **CVSS** y la versión que lo corrige.
5. **Decisión:** si algún CVE supera el umbral, **el build falla**.

| Concepto | Significado |
|---|---|
| **CVE** | Identificador público de una vulnerabilidad (ej. `CVE-2026-47884`) |
| **CVSS** | Gravedad de 0 a 10: media 4–6,9 · **alta 7–8,9** · **crítica 9–10** |
| **NVD** | Base pública del NIST donde se publican los CVE |

---

## 3. Configuración en Maven (`Prototipo/pom.xml`)

### ❌ CÓDIGO ANTIGUO (commit `c1afc13`)

El plugin existía, pero **solo se ejecutaba a mano** (no estaba en el CI) y la versión 12.1.0 fallaba al descargar la NVD.

```xml
<plugin>
    <groupId>org.owasp</groupId>
    <artifactId>dependency-check-maven</artifactId>
    <version>12.1.0</version>
    <configuration>
        <failBuildOnCVSS>7.0</failBuildOnCVSS>
        <format>HTML,JSON</format>
        <skipTestScope>false</skipTestScope>
    </configuration>
</plugin>
```

### ✅ CÓDIGO NUEVO

```xml
<plugin>
    <groupId>org.owasp</groupId>
    <artifactId>dependency-check-maven</artifactId>
    <version>12.2.2</version>
    <configuration>
        <failBuildOnCVSS>7.0</failBuildOnCVSS>
        <failOnError>true</failOnError>
        <nvdApiKeyEnvironmentVariable>NVD_API_KEY</nvdApiKeyEnvironmentVariable>
        <dataDirectory>${dependency-check.dataDirectory}</dataDirectory>
        <outputDirectory>${dependency-check.reportDirectory}</outputDirectory>
        <nvdMaxRetryCount>10</nvdMaxRetryCount>
        <!-- Los DLL detectados son bibliotecas nativas JNI, no ensamblados .NET. -->
        <assemblyAnalyzerEnabled>false</assemblyAnalyzerEnabled>
        <formats><format>HTML</format><format>JSON</format></formats>
        <skipTestScope>${dependency-check.skipTestScope}</skipTestScope>
    </configuration>
</plugin>
```

| Línea | Qué hace |
|---|---|
| `version 12.2.2` | La 12.1.0 fallaba al procesar la NVD (una URL excedía la columna de 1.000 caracteres). La 12.2.2 lo corrige. |
| `failBuildOnCVSS 7.0` | Cualquier CVE **alto o crítico** rompe el build. |
| `failOnError true` | Si la NVD no responde, **falla**. "No pude revisar" no equivale a "está seguro". |
| `nvdApiKeyEnvironmentVariable` | La clave de la NVD se lee de un *secret* de GitHub, nunca se escribe en el código. |
| `skipTestScope` (variable) | Permite ejecutar el **mismo plugin** en dos puertas: solo producción, o producción + pruebas. |

Dos perfiles adicionales:

```xml
<!-- Solo genera evidencia completa; la puerta siguiente mantiene CVSS 7 y failOnError. -->
<profile>
    <id>seguridad-reporte</id>
    ... <failBuildOnCVSS>11</failBuildOnCVSS> ...
</profile>
<!-- Autorizado exclusivamente para la puerta de pruebas hasta 2027-01-03 UTC. -->
<profile>
    <id>seguridad-test-aprobada</id>
    ... <suppressionFile>${project.basedir}/config/propuesta-supresiones-test.xml</suppressionFile> ...
</profile>
```

- **`seguridad-reporte`:** umbral 11 (imposible de alcanzar) para que **siempre** se genere el reporte completo, con todos los CVE visibles. No es una puerta, es evidencia.
- **`seguridad-test-aprobada`:** activa la aceptación de riesgo (sección 6) **solo** donde el CI lo pide.

---

## 4. Las puertas en el pipeline (`.github/workflows/ci.yml`)

### ❌ ANTES (commit `c1afc13`)

El CI solo compilaba, probaba y corría SonarCloud. **No había ningún análisis de dependencias.**

```yaml
- name: Compilar y probar
  run: ./mvnw -B -ntp verify
- name: Análisis estático y puerta de calidad (SonarCloud)
  run: ./mvnw -B -ntp sonar:sonar -Dsonar.qualitygate.wait=true
```

### ✅ AHORA

```yaml
- name: Caché de datos OWASP
  uses: actions/cache@v4
  with:
    path: ~/.m2/seccioncritica-dependency-check-12.2.2
    key: dependency-check-12.2.2-${{ runner.os }}-${{ github.run_id }}
    restore-keys: dependency-check-12.2.2-${{ runner.os }}-

# PUERTA 1 — Producción: solo lo que va dentro del JAR. Sin excepciones.
- name: Dependencias de producción y vulnerabilidades
  run: ./mvnw -B -ntp -Ddependency-check.skipTestScope=true
       -Ddependency-check.reportDirectory=target/security-produccion
       org.owasp:dependency-check-maven:check

# EVIDENCIA — Reporte completo sin supresiones (nada queda oculto).
- name: Reporte completo sin supresiones
  run: ./mvnw -B -ntp -Pseguridad-reporte -Ddependency-check.skipTestScope=false
       -Ddependency-check.reportDirectory=target/security-completo
       org.owasp:dependency-check-maven:check

# PUERTA 2 — Completa: producción + pruebas, con la excepción de riesgo aprobada.
- name: Puerta de dependencias completas
  run: ./mvnw -B -ntp -Pseguridad-test-aprobada -Ddependency-check.skipTestScope=false
       -Ddependency-check.reportDirectory=target/security-puerta-test
       org.owasp:dependency-check-maven:check

# ENTREGA — Solo se llega aquí si TODAS las puertas anteriores pasaron.
- name: Preparar y comprobar JAR ejecutable
  ...
- name: Publicar JAR y checksum
  uses: actions/upload-artifact@v4
```

- La **caché** evita descargar los 438.645 registros de la NVD en cada ejecución.
- **No se usa `continue-on-error`**: si una puerta falla, los pasos del JAR se **omiten** y no hay entrega.
- La **puerta de producción** nunca usa la excepción; solo la usa la puerta completa.

---

## 5. Pruebas de que la configuración es correcta

No basta con "confiar" en el XML: dos pruebas automáticas verifican la política.

### Umbral CVSS (`scripts/cvss-policy/src/test/java/CvssPolicyTest.java`)

Llama al motor real de Dependency-Check con una vulnerabilidad **ficticia** y un puntaje controlado:

```java
private void check(double score) throws Exception {
    // Lee el umbral real del pom.xml y comprueba que la versión del plugin coincida
    float threshold = Float.parseFloat(nodes.item(0).getTextContent());
    assertEquals(7.0f, threshold);
    var mojo = new CheckMojo();
    // ... crea una vulnerabilidad ficticia con el puntaje "score"
    var vulnerability = new Vulnerability("CONTROLADO-NO-ES-CVE");
    vulnerability.setCvssV3(metric);
    dependency.addVulnerability(vulnerability);
    // ... ejecuta la decisión real del plugin
    gate.invoke(mojo, (Object) new Dependency[]{dependency});
}

@Test void menorQueSietePasa()    { assertDoesNotThrow(() -> check(6.9)); }
@Test void sieteBloquea()         { assertThrows(MojoFailureException.class, () -> check(7.0)); }
@Test void mayorQueSieteBloquea() { assertThrows(MojoFailureException.class, () -> check(7.1)); }
```

**Resultado:** 6,9 pasa · 7,0 bloquea · 7,1 bloquea. El límite está exactamente donde dice la política.

### Workflow (`scripts/test_security_workflow.py`)

```python
def test_production_and_full_scans_are_both_required(self):
    self.assertNotIn('continue-on-error', workflow)                 # ninguna puerta se puede saltar
    self.assertNotIn('seguridad-test-aprobada', production)         # producción SIN excepciones
    self.assertIn('-Pseguridad-test-aprobada', test_gate)           # excepción solo en pruebas
    self.assertLess(workflow.index('Puerta de dependencias completas'),
                    workflow.index('Publicar JAR y checksum'))      # la puerta va ANTES de la entrega
```

---

## 6. Lo que encontró y cómo se corrigió

### Primer escaneo: 33 vulnerabilidades altas o críticas

| Componente | CVE ≥ 7 | CVSS máximo | Alcance |
|---|---:|---:|---|
| Spring Framework 7.0.8 | 12 | **9,8** | producción (transitiva) |
| Tomcat 11.0.22 | 14 | **9,8** | producción (transitiva) |
| Spring Security 7.1.0 | 3 | 9,1 | producción (transitiva) |
| PostgreSQL JDBC 42.7.11 | 1 | 8,2 | producción (directa) |
| HttpClient / HttpCore (en Testcontainers) | 3 | 9,1 | **solo pruebas** |
| **Total** | **33** | | |

### Corrección: actualización de versiones (commit `951deb4`)

```diff
 <parent>
     <groupId>org.springframework.boot</groupId>
     <artifactId>spring-boot-starter-parent</artifactId>
-    <version>4.1.0</version>
+    <version>4.1.3</version>
 </parent>

+<!-- Seguridad pgJDBC: corrige también los avisos publicados después del BOM de Boot 4.1.3. -->
+<postgresql.version>42.7.15</postgresql.version>
```

| Dependencia | Antes | Después |
|---|---|---|
| Spring Boot (arrastra Framework, Security, Tomcat, Log4j) | 4.1.0 | **4.1.3** |
| Spring Framework | 7.0.8 | 7.0.11 |
| Spring Security | 7.1.0 | 7.1.3 |
| Tomcat Embed Core | 11.0.22 | 11.0.27 |
| Log4j API | 2.25.4 | 2.25.5 |
| PostgreSQL JDBC | 42.7.11 | **42.7.15** |

Tras la actualización: **116 pruebas en verde** y cobertura 95 % líneas / 81,3 % ramas (no se rompió nada).

### Segundo escaneo: 33 → 3 (−91 %)

| | Primer escaneo | Segundo escaneo |
|---|---:|---:|
| CVE ≥ 7 en **producción** | 30 | **0** |
| CVE ≥ 7 en **pruebas** | 3 | 3 |
| **Total** | **33** | **3** |

---

## 7. Las 3 restantes: aceptación de riesgo controlada

Las 3 que quedan están en `docker-java-transport-zerodep 3.7.1`, que Testcontainers usa **solo en las pruebas**:

- **No van dentro del JAR** de producción (verificado en el árbol de dependencias y en el JAR).
- **No existe versión corregida**: Testcontainers 2.0.5 ya es la última y el [issue 11973](https://github.com/testcontainers/testcontainers-java/issues/11973) sigue abierto.
- Agregar HttpClient nuevo aparte **no sirve**: las clases vulnerables vienen *empaquetadas dentro* del JAR de docker-java.

Opciones: quitar las pruebas con PostgreSQL (se pierde calidad), desactivar la puerta (se pierde seguridad) o **aceptar el riesgo de forma controlada**. Se eligió la tercera.

### `Prototipo/config/propuesta-supresiones-test.xml`

```xml
<suppressions xmlns="https://jeremylong.github.io/DependencyCheck/dependency-suppression.1.3.xsd">
    <suppress until="2027-01-03Z">
        <notes>Test: docker-java-transport-zerodep 3.7.1, HttpClient 5.5.1 sombreado, CVSS 9.1;
               aceptación de un integrante, vence 2027-01-03 UTC.</notes>
        <sha1>65c367c5802c3ad030ef79fef924296d8e4990f4</sha1>
        <cve>CVE-2026-71290</cve>
    </suppress>
    <suppress until="2027-01-03Z">
        <sha1>6cb5345bd550735be72fd0ece15bd2ca1ed27595</sha1>
        <cve>CVE-2026-54399</cve>
    </suppress>
    <!-- ... 5 entradas en total: 3 CVE sobre 3 archivos exactos -->
</suppressions>
```

| Restricción | Cómo se garantiza |
|---|---|
| **Acotada** | Cada regla combina un **CVE** con el **SHA-1** de un archivo exacto. Otro CVE u otra versión vuelve a bloquear. |
| **Con vencimiento** | `until="2027-01-03Z"`. Se probó que una copia vencida vuelve a bloquear. |
| **Solo pruebas** | El perfil se activa únicamente en la puerta completa; producción no lo usa. |
| **Visible** | El reporte completo sin supresiones sigue mostrando los 3 CVE. |
| **Documentada** | Notas en el XML + informe con responsable y motivo. |

---

## 8. Evidencia en GitHub

Repositorio: https://github.com/SuazoDino/SeccionCritica

### 8.1 La puerta **bloquea** la entrega — ejecución tras el PR #5

🔗 https://github.com/SuazoDino/SeccionCritica/actions/runs/47442370915

| Paso | Resultado |
|---|---|
| Dependencias de producción y vulnerabilidades | ✅ success |
| Reporte completo sin supresiones | ✅ success |
| **Puerta de dependencias completas** | ❌ **failure** (CVE-2026-71290, CVE-2026-54399, CVE-2026-54428) |
| Preparar y comprobar JAR ejecutable | ⏭️ **skipped** |
| Publicar JAR y checksum | ⏭️ **skipped** |

**Conclusión:** con vulnerabilidades sin gestionar, **no hubo entrega**.

### 8.2 Con el riesgo gestionado, la entrega **avanza** — ejecución tras el PR #6

🔗 https://github.com/SuazoDino/SeccionCritica/actions/runs/47449670210

| Paso | Resultado |
|---|---|
| Dependencias de producción y vulnerabilidades | ✅ success |
| Reporte completo sin supresiones | ✅ success |
| **Puerta de dependencias completas** | ✅ **success** |
| Preparar y comprobar JAR ejecutable | ✅ success (arranque + `/actuator/health` = `UP`) |
| Publicar JAR y checksum | ✅ success |

Artefactos publicados:
- `aplicacion-42f4fbc5db3efc990bdf3d7207642bc3ce93c8dd` — JAR + `SHA256SUMS`
- `reportes-calidad` — reportes HTML/JSON de Dependency-Check (producción, completo y puerta de pruebas)

### 8.3 Pull requests y commits

| Enlace | Contenido |
|---|---|
| [PR #5](https://github.com/SuazoDino/SeccionCritica/pull/5) | Implementa las puertas y actualiza las dependencias |
| [PR #6](https://github.com/SuazoDino/SeccionCritica/pull/6) | Activa la aceptación de riesgo solo en la puerta de pruebas |
| [Commit `951deb4`](https://github.com/SuazoDino/SeccionCritica/commit/951deb4) | Diff del `pom.xml`: Spring Boot 4.1.3, pgJDBC 42.7.15, Dependency-Check 12.2.2 |

### Resumen de la evidencia

| Momento | Evidencia | Qué demuestra |
|---|---|---|
| Primer escaneo | 33 CVE ≥ 7 (máx. 9,8) con las 116 pruebas en verde | Detecta lo que las pruebas no ven |
| Commit `951deb4` | Spring Boot 4.1.3, pgJDBC 42.7.15 | Llevó a corregir |
| Segundo escaneo | 33 → 3 (−91 %); producción en **0** | La corrección funcionó |
| Run `47442370915` | ❌ Puerta falla, JAR omitido | La puerta **bloquea** |
| Run `47449670210` | ✅ JAR + SHA-256 publicados | Con el riesgo gestionado, **entrega** |
