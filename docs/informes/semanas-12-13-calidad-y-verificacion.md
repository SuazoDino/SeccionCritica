# Refactorización, deuda técnica y verificación en Sección Crítica (v1.1)

**SW707 Construcción de Software II — Semanas 12 y 13 consolidadas**

Este documento reúne en un solo lugar las decisiones, refactorizaciones y prácticas de verificación de las Semanas 12 y 13 que tienen **impacto real y medible** en **Sección Crítica v1.1**. Todo lo listado está implementado, probado y automatizado en el repositorio.

---

## 1. Resumen ejecutivo: evolución de v1.0 a v1.1

En la v1.1 se agregaron las funciones operativas del sistema (activación de cuenta, bloqueo tras 5 intentos fallidos, lista de espera con asignación automática, historial, constancia en PDF y panel de administración con rol `ADMIN`). Para evitar que ese crecimiento degradara la arquitectura o introdujera regresiones, se aplicaron refactorizaciones guiadas por métricas (Semana 12) y verificación estructural con mutación (Semana 13).

| Indicador | v1.0 (parcial) | v1.1 tras funciones nuevas | v1.1 final (S12 + S13) | Qué garantiza en el proyecto |
|---|---|---|---|---|
| **Pruebas automatizadas** | 37 | 94 | **111** (0 fallos) | Red de seguridad ante cambios y despliegues |
| **Pruebas unitarias puras** (sin Spring/BD) | 2 | 11 | **28** (~1 ms c/u) | Feedback instantáneo de reglas y dominio |
| **Reglas de arquitectura** (ArchUnit) | 0 | 5 | **5** | Nadie puede saltarse capas (`controller → service → repository`) |
| **Cobertura de líneas** (JaCoCo) | no medida | 94,8 % | **95,1 %** (CI exige ≥ 85 %) | Ningún flujo nuevo entra sin pruebas |
| **Cobertura de ramas** (JaCoCo) | no medida | 77,9 % | **81,4 %** (CI exige ≥ 75 %) | Todas las decisiones `if/else` relevantes están probadas |
| **Mutation score** (PIT, lógica pura) | no medido | **44,6 %** | **95,3 %** (fuerza: 99,5 %) | Las pruebas detectan bugs reales, no solo ejecutan líneas |
| **Complejidad ciclomática máx. (McCabe)** | < 10 | 11 (3 métodos en riesgo) | **9** (0 en riesgo, prom. 1,69) | Todos los métodos son simples de entender y probar |
| **Índice de Mantenibilidad (MI < 65)** | 0 | 1 método (58,3) | **0** (prom. 122,4 SEI / 71,6 de 100) | Sin métodos largos ni difíciles de mantener |
| **Pipeline CI / Quality Gate** | no había | GitHub Actions + SonarCloud | **CI + JaCoCo (líneas/ramas) + SonarCloud** | Bloqueo automático de PRs que degraden la calidad |

---

## 2. Refactorizaciones con utilidad real en el código (Semana 12)

En lugar de cambios cosméticos, se aplicaron tres refactorizaciones del catálogo de Fowler donde había dolor real de mantenimiento o riesgo de inconsistencia.

### 2.1 *Replace Conditional with Polymorphism*: una sola fuente de verdad para las reglas de matrícula

- **El problema real (Cirugía de escopeta + OO Abuser):** Las reglas de matrícula eran una cadena de `if → throw` en `MatriculaCommandService` (complejidad total de la clase: **52**) y estaban **copiadas** en `MatriculaService.evaluar` para que la pantalla de oferta anticipara por qué un alumno no podía tomar una sección. Cambiar una regla exigía editar dos clases y arriesgaba que la pantalla prometiera una vacante que el servidor luego rechazaba.
- **La solución:** Interfaz `ReglaMatricula` con **7 implementaciones independientes** en `service/reglas/` (`CursoNoAprobado`, `UnaSeccionPorCurso`, `CupoDisponible`, `PrerrequisitoAprobado`, `LimiteDeCreditos`, `SinCruceDePracticas` y `DentroDelPlazo`), coordinadas por `ReglasMatricula`.

```java
public interface ReglaMatricula {
    Optional<Impedimento> evaluar(Solicitud solicitud);
}
```

- **Utilidad práctica:**
  1. **Cero duplicación:** La matrícula transaccional (`reglas.exigir(solicitud)`), la asignación automática de lista de espera y la vista de oferta (`reglas.paraLaOferta(solicitud)`) ejecutan **exactamente la misma lista de objetos**.
  2. **Extensibilidad limpia:** La regla `DentroDelPlazo` (que valida fechas del calendario académico cuando `APLICAR_PLAZO_MATRICULA=true`) se agregó como una clase nueva sin tocar ninguna de las otras seis reglas.
  3. **Métricas:** La complejidad total de `MatriculaCommandService` cayó de **52 a 29** y cada regla tiene McCabe entre 2 y 5.
  4. **Testabilidad:** Cada regla se prueba en memoria en 1 ms sin levantar Spring ni base de datos (`ReglasMatriculaTest`).

También se aplicó la variante por tabla de datos en `CuentaService.validar` (`List<ReglaClave>`), bajando su McCabe de **11 (riesgo) a 7**.

### 2.2 *Introduce Parameter Object*: eliminar listas largas de parámetros

- **El problema real (*Primitive Obsession*):** Crear una sección desde administración requería pasar 9 parámetros sueltos (`cursoId`, `nombre`, `cupo`, día/inicio/fin de teoría y día/inicio/fin de práctica), y evaluar una regla requería pasar estudiante, curso, sección, sesiones, posición en fila y origen.
- **La solución:** Records inmutables `Solicitud` (junto con `ContextoEstudiante`) para las reglas, y `NuevaSeccion`, `NuevoCurso` y `NuevoAlumno` para administración.
- **Utilidad práctica:** Firmas de un solo parámetro, enlace directo con formularios de Spring MVC (`@ModelAttribute NuevaSeccion`) y contratos claros entre capas.

### 2.3 *Extract Method* guiado por McCabe e Índice de Mantenibilidad (MI)

Usar **ambas métricas** demostró ser indispensable porque ven problemas distintos:

| Método | Qué métrica dio la alerta | Antes | Intervención (*Extract Method*) | Después |
|---|---|---|---|---|
| `InicioService.avisos` | **McCabe = 11** (riesgo) | Un solo método armaba todos los avisos del estudiante | Dividido en `avisosDeLaFila`, `avisoDeLaFila`, `avisosDeEspera` y `cierreMatricula` | **McCabe = 6** |
| `AdminService.bloque` | **McCabe = 10** (límite) | Validación de día y franja horaria mezcladas | Dividido en `dia`, `minutos` y `validarFranja` | **McCabe = 1** |
| `ConstanciaService.generar` | **MI = 58,3** (bajo, < 65) con McCabe = 5 | 61 líneas que abrían el PDF, armaban cabecera, datos, tabla y pie | Dividido en `encabezado`, `datosDelEstudiante`, `tablaDeCursos` y `filaDeCurso` | **MI = 81,9** (23 líneas) |

> **Lección práctica:** `ConstanciaService.generar` tenía complejidad ciclomática 5 (aparentemente sano), pero 61 líneas de manipulación de PDF. McCabe no lo detectó; el Índice de Mantenibilidad sí.

---

## 3. Patrón *Strangler Fig*: integración gradual con el sistema académico real (Semana 12)

En producción, Sección Crítica debe consultar al sistema académico de la universidad si el alumno está habilitado, sin arriesgar un corte total (*Big Bang*).

- **Implementación:**
  - `VerificadorAcademicoDemo`: implementación simulada actual.
  - `VerificadorAcademicoHttp`: cliente HTTP real (`GET {url}/estudiantes/{id}/habilitacion` → `{"habilitado": true|false, "motivo": "…"}`).
  - `VerificadorEnrutado` (**fachada de enrutamiento**): decide por configuración qué porcentaje de estudiantes va al servicio HTTP real y cuál al simulado, con reparto determinista por `estudianteId` y protegido por `VerificacionAcademicaService` (timeout, 3 reintentos y circuit breaker; un "no habilitado" es respuesta de negocio válida y **no** abre el circuito).
- **Transición sin recompilar:**
  - **T1 (actual):** `VERIFICACION_ACADEMICA_PORCENTAJE=0` → 100 % al simulado, pero el cliente HTTP ya está integrado y probado contra un servidor HTTP real en `StranglerFigVerificacionTest`.
  - **T2 (canario):** `VERIFICACION_ACADEMICA_URL=https://…` y `PORCENTAJE=10..90` → migración gradual en caliente.
  - **T3 (final):** `PORCENTAJE=100` → todo el tráfico va al sistema real.

---

## 4. Gestión de deuda técnica: qué se pagó y qué bloquea la nube (Semana 12)

Clasificación con el **cuadrante de Fowler** enfocada en decisiones de ingeniería:

### Deudas pagadas en v1.1
- **Reglas de matrícula duplicadas** (*Prudente / Inadvertida*) → Pagada con `ReglaMatricula`.
- **Interbloqueo al liberar vacante con lista de espera** (*Prudente / Inadvertida*) → Si el alumno que se retiraba y el primero de la fila operaban al mismo tiempo, el orden de bloqueo podía cruzarse. Se resolvió con `FOR UPDATE SKIP LOCKED` más un barrido periódico (`BarridoListaEspera`).
- **3 métodos con McCabe ≥ 10 y 1 con MI < 65** (*Temeraria / Deliberada*) → Pagada y vigilada en CI.
- **Plazo de matrícula sin aplicar en comandos** (*Prudente / Deliberada*) → Pagada con la regla `DentroDelPlazo`.
- **Cuentas demo expuestas fuera del perfil demo** (*Prudente / Deliberada*) → La clave demo y las pistas de acceso solo existen cuando `seccioncritica.demo=true`.

### Deudas pendientes que importan para el despliegue en la nube
Con el código ya sano en McCabe y MI, las métricas justifican que el siguiente esfuerzo **no vaya a más refactorización**, sino a infraestructura cloud:

1. **Migraciones versionadas (Flyway):** Reemplazar `schema.sql` (`spring.sql.init.mode=always`) para que múltiples instancias en la nube no ejecuten DDL al mismo tiempo.
2. **Sesiones compartidas (Spring Session JDBC):** Hoy la sesión HTTP vive en memoria; detrás de un balanceador de carga debe persistirse en PostgreSQL.
3. **Notificador SMTP real:** Reemplazar `NotificadorRegistro` (que imprime enlaces en el log) por envío de correo real en producción.

---

## 5. Verificación efectiva: pirámide, TDD y pruebas de mutación (Semana 13)

### 5.1 Rebalanceo de la pirámide de pruebas y aislamiento con dobles

Al terminar la Semana 12 había 94 pruebas, pero solo 11 eran unitarias puras (pirámide invertida). Se reforzó la base hasta **28 pruebas unitarias** que corren en milisegundos, manteniendo las pruebas de integración donde la realidad es irreemplazable:

| Nivel | Pruebas | Tiempo | Criterio de uso en Sección Crítica |
|---|---:|---|---|
| **Unitarias puras** (`ModeloTest`, `ReglasMatriculaTest`, `CuentaServiceTest`, `VerificacionAcademicaServiceTest`, `SeccionTest`, `ArquitecturaTest`) | **33** | ~1–15 ms | Reglas de negocio, formato de horarios, validación de claves, límites de vacantes y fronteras de arquitectura (ArchUnit). Cero Spring, cero BD. |
| **Integración en fronteras** (`MatriculaServiceH2Test`, `MatriculaServicePostgresTest`, `StranglerFigVerificacionTest`, `InicioServiceTest`) | **45** | 35–220 ms | **No se usan mocks para la concurrencia:** `SELECT … FOR UPDATE` y `SKIP LOCKED` se verifican con hilos reales contra H2 y contra **PostgreSQL 17 real (Testcontainers)**. El cliente HTTP se prueba contra un servidor HTTP real local. |
| **Sistema / E2E** (`AccesoTest`, `FuncionesTest`, `PaginasTest`, `ServicioExternoCaidoTest`) | **33** | 70–230 ms | Flujo HTTP completo con MockMvc, sesión, CSRF, roles, descarga de PDF y degradación controlada (503). |

En las pruebas unitarias se aplicaron los **dobles de prueba** donde aportan aislamiento real:
- **Mock (Mockito):** Verificar que `CuentaService.cambiarClave` llame a `notificador.avisarCambioDeClave(cuenta)` **exactamente una vez**, y que si la clave actual falla **no guarde nada ni notifique** (`verifyNoInteractions(notificador)`).
- **Spy:** Contabilizar el reparto exacto (30 % / 70 %) entre el verificador simulado y el nuevo en `VerificadorEnrutado`.
- **Stub / Fake:** `Clock` fijo para probar `DentroDelPlazo` sin depender de la hora del sistema; servidor HTTP embebido para el cliente académico.

### 5.2 TDD y pruebas de caracterización en casos reales

- **TDD para concurrencia (Red → Green → Refactor):** El interbloqueo de la lista de espera se atacó escribiendo primero `elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo`, que lanzaba dos hilos sincronizados y fallaba por timeout (> 3 s) tanto en H2 como en PostgreSQL (**Red**). Luego se introdujo `FOR UPDATE SKIP LOCKED` hasta pasar (**Green**) y finalmente se extrajo el barrido periódico (**Refactor**).
- **Prueba de caracterización antes de refactorizar:** Antes de tocar las reglas de matrícula para volverlas polimórficas, se escribió `laOfertaAnticipaPorQueNoPuedesMatricularte`, congelando que el diagnóstico de la vista coincide con el rechazo transaccional.

### 5.3 Pruebas de mutación (PIT): por qué el 94,8 % de cobertura engañaba

La mayor utilidad de la Semana 13 fue comprobar con datos que **la cobertura de líneas sola da una falsa sensación de seguridad**.

Al ejecutar **PIT (`pitest-maven`)** por primera vez sobre la lógica de negocio y el modelo usando las pruebas unitarias, el código tenía **94,8 % de cobertura de líneas**, pero el **mutation score fue de solo 44,6 %** (sobrevivieron 12 mutantes en código cubierto y 96 no tenían cobertura unitaria).

| Bug inyectado por PIT que sobrevivía (las pruebas seguían en verde) | Riesgo real en producción | Prueba unitaria agregada que lo mata |
|---|---|---|
| En `LimiteDeCreditos`: cambiar `creditos <= libres` por `<` | Un alumno que tomaba un curso para llegar **exactamente** a su tope de créditos era rechazado por error | `llegarExactamenteAlMaximoDeCreditosEstaPermitido` |
| En `BloqueHorario.cruzaPracticaCon`: cambiar `<` por `<=` | Dos prácticas contiguas (ej. 10:00–12:00 y 12:00–14:00) se bloqueaban como si se cruzaran | `soloLasPracticasQueSeSolapanSeCruzan` |
| En `CuentaService.nuevoToken`: **borrar la llamada a `SecureRandom.nextBytes`** | **Fallo grave de seguridad:** todos los enlaces de recuperación de contraseña se generaban con un arreglo de ceros (token predecible) | `laRecuperacionEnviaUnEnlaceConElDominioConfigurado` (verifica que dos tokens seguidos sean distintos y de 43 caracteres Base64-URL) |
| En `VerificadorEnrutado`: cambiar `porcentaje > 0` por `>= 0` | Imposible arrancar la aplicación en fase T1 (`porcentaje = 0`) sin configurar la URL del servidor real | `enFaseT2ElServidorRealRecibeSoloSuParte` |
| En `SeccionOferta.pocasVacantes`: alterar los bordes | Mostrar el aviso "¡Últimas vacantes!" en secciones donde nadie se había matriculado aún | `ultimasVacantesSoloCuandoYaHayMatriculados` |

Tras agregar las pruebas unitarias que matan esos mutantes y exigir **cobertura de ramas ≥ 75 %** en JaCoCo:
- **Mutation score:** subió de **44,6 % a 95,3 %** (182 de 191 mutantes eliminados).
- **Fuerza de las pruebas:** **99,5 %** (solo queda 1 mutante sobreviviente en `FechaClave.cuando`, `d > 1` → `d >= 1`, que es un **mutante equivalente** porque `d == 1` ya retorna en la línea anterior).

---

## 6. Comandos para reproducir todas las verificaciones

Desde la carpeta [`Prototipo/`](../../Prototipo/):

```bash
# 1. Suite completa (111 pruebas, PostgreSQL en Testcontainers, ArchUnit y umbrales JaCoCo: líneas ≥ 85 %, ramas ≥ 75 %)
./mvnw clean verify
# Reporte JaCoCo: target/site/jacoco/index.html

# 2. Solo la base de pruebas unitarias rápidas (ejecución en milisegundos)
./mvnw test -Dtest='ModeloTest,ReglasMatriculaTest,CuentaServiceTest'

# 3. Pruebas de mutación con PIT (~20 s)
./mvnw test-compile org.pitest:pitest-maven:mutationCoverage
# Reporte PIT: target/pit-reports/index.html

# 4. Complejidad ciclomática (PMD) e Índice de Mantenibilidad (Halstead + McCabe + LOC)
./mvnw -f metricas/pom.xml pmd:pmd
python3 metricas/mantenibilidad.py metricas/target/pmd.xml
```

