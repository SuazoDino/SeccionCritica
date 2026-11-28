# Sección Crítica · Prototipo local

Motor de matrícula para el período de demostración 2026-II. Java 21, Spring Boot 4.1.0, Thymeleaf y Spring JDBC. Interfaz responsive con CSS propio, sin compilación de frontend.

## Ejecutar ahora

Requisito: JDK 21. El wrapper descarga Maven 3.9 la primera vez.

```powershell
Set-Location C:\SeccionCritica\Prototipo
.\mvnw.cmd spring-boot:run
```

Abre http://localhost:8080. El perfil predeterminado `demo` usa H2 en memoria con compatibilidad PostgreSQL. Los datos se reinician al detener la aplicación. La aplicación abre directamente en el inicio de sesión. Cuentas de prueba (la pantalla no las muestra, como en un portal real):

| Código | Estudiante | Contraseña |
|---|---|---|
| `20230001A` | Ana Torres | `Matricula2026` |
| `20230002B` | Luis Ramos | `Matricula2026` |
| `20230003C` | María Flores | `Matricula2026` |
| `20230006F` | Carla Ríos | sin activar: prueba el primer acceso con "Activa tu cuenta" |
| `admin` | Coordinación académica (administrador) | `Matricula2026` |

La contraseña `Matricula2026` solo existe en el perfil `demo` (`data-demo.sql`). Con cualquier otro perfil las cuentas empiezan **sin activar** y cada estudiante crea su contraseña con el enlace que recibe en su correo.

## PostgreSQL

Inicia Docker y define una contraseña local antes de levantar la base:

```powershell
Copy-Item .env.example .env
$env:DB_PASSWORD='elige-una-clave-local'
docker compose up -d db
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=postgres"
```

Así las cuentas quedan sin activar, como en producción: pide el enlace en "Activa tu cuenta" y cópialo del registro de la aplicación (línea `Correo de activación para …`). Para usar PostgreSQL con las cuentas y la contraseña de demostración, activa los dos perfiles en este orden: `"-Dspring-boot.run.profiles=demo,postgres"`.

En la nube, el primer administrador se crea al arrancar con `ADMIN_USUARIO` y `ADMIN_CLAVE` (mínimo 12 caracteres). Solo se crea si no existe, así que las variables pueden quedarse configuradas.

Otras variables: `APLICAR_PLAZO_MATRICULA=true` impide matricularse fuera de las fechas del calendario; `VERIFICACION_ACADEMICA_URL` y `VERIFICACION_ACADEMICA_PORCENTAJE` (0–100) llevan una parte de los estudiantes al sistema académico real (Strangler Fig, ver el informe de la Semana 12).

También se admiten `DB_URL`, `DB_USER`, `PORT`, `URL_PUBLICA` (base de los enlaces de activación y recuperación) y `RECORDARME_CLAVE` (firma de la cookie "Mantener la sesión iniciada"; fíjala en la nube para que sobreviva reinicios y sirva en todas las instancias). El esquema se crea si no existe, y los datos iniciales se insertan por identificador sin reponer cupos consumidos. El volumen de Docker conserva la información. `schema.sql` elimina las columnas de horario que versiones anteriores guardaban en `seccion`; para cambios futuros conviene incorporar una herramienta de migraciones (Flyway).

## Antes de una demostración en vivo

1. `.\mvnw.cmd test` debe terminar sin fallos.
2. `.\mvnw.cmd -DskipTests package` y ejecutar `java -jar target/seccion-critica-1.0.0.jar`: arranca más rápido que `spring-boot:run` y no depende de Maven.
3. Comprobar http://localhost:8080/actuator/health → `{"status":"UP"}`.
4. Con H2 basta reiniciar la aplicación para volver a los datos iniciales. Con PostgreSQL: `docker compose down -v` y volver a levantar.
5. Sin internet la página funciona igual: solo cambia la tipografía por la del sistema.

## Demostración

1. Ana: matricular Construcción de software (una sola vacante).
2. Cerrar sesión, ingresar como Luis e intentar el mismo curso: rechazo por cupo.
3. Ana: retirar el curso; Luis puede matricularlo después.
4. Luis: Estructuras de datos exige Programación I aprobada (no aparece en su oferta).
5. Luis: matricular Programación I A y luego Matemática discreta: cruce entre prácticas del miércoles.
6. Luis: con Programación I (4 créditos), Construcción de software (5) excede su máximo de 8, si el cupo está libre.
7. Programación I B tampoco puede matricularse si ya se tiene la sección A.

## Pruebas

```powershell
.\mvnw.cmd test
```

Para la verificación de entrega v1.0 ejecutar `.\mvnw.cmd clean verify`. El informe final,
runtime, resiliencia, errores, evidencia y trazabilidad está en [`../docs/informes/informe-final-v1.0.md`](../docs/informes/informe-final-v1.0.md).

La especificación de contratos, invariantes y evidencia de concurrencia está en
[`../docs/tecnica/contratos-matricula-y-concurrencia.md`](../docs/tecnica/contratos-matricula-y-concurrencia.md). El análisis del árbol Maven,
licencias y auditoría OWASP está en [`../docs/tecnica/analisis-dependencias.md`](../docs/tecnica/analisis-dependencias.md).

Complejidad ciclomática (PMD) e Índice de Mantenibilidad por método. El análisis y las cifras están en [`../docs/informes/semanas-12-13-calidad-y-verificacion.md`](../docs/informes/semanas-12-13-calidad-y-verificacion.md):

```powershell
.\mvnw.cmd -f metricas/pom.xml pmd:pmd
python metricas/mantenibilidad.py metricas/target/pmd.xml
```

Para generar el árbol y ejecutar la auditoría bajo demanda:

```powershell
.\mvnw.cmd dependency:tree "-DoutputFile=target/dependency-tree.txt"
.\mvnw.cmd org.owasp:dependency-check-maven:check
```

- `service/MatriculaServiceH2Test` y `service/MatriculaServicePostgresTest` ejecutan las mismas pruebas (`ReglasMatriculaTestBase`): matrícula y retiro, retiro repetido, cada regla académica, identificadores inexistentes y carreras con hilos coordinados para último cupo, horarios y créditos por estudiante. Usan transacciones reales; las carreras no comparten una transacción. La clase de PostgreSQL usa Testcontainers y requiere Docker para reproducirse.
- `controller/AccesoTest` cubre el inicio de sesión (correcto, incorrecto, código en minúsculas), el cierre de sesión, que un POST sin token CSRF no se procese, la redirección al login sin sesión y la recuperación de contraseña completa: validaciones de la clave nueva, enlace de un solo uso, enlace vencido o inventado y anulación del enlace anterior al pedir uno nuevo. También la activación de una cuenta nueva, el bloqueo tras 5 fallos (incluso con la clave correcta, sin afectar otras cuentas, y su fin al vencer o al recuperar la contraseña) y "Mi cuenta": datos con el correo oculto y cambio de contraseña con la actual.
- `service/ReglasMatriculaTestBase` (H2 y PostgreSQL) también cubre la lista de espera: asignación al primero al liberarse la vacante, descarte de quien ya no cumple las reglas con paso al siguiente, reglas exigidas al entrar a la fila y salida automática al matricularse en otra sección del curso. `elRetiroNoEsperaAlCandidatoOcupadoYNoHayInterbloqueo` reproduce con dos hilos el cruce que antes interbloqueaba (el primero de la fila ocupado mientras otro se retira) y comprueba que el retiro termina sin esperar, que la vacante queda reservada y que el barrido la asigna. Con el bloqueo anterior esta prueba falla en H2 y en PostgreSQL.
- `controller/FuncionesTest` recorre por HTTP la lista de espera, el historial, la constancia PDF (rechazo sin matrículas, tipo `application/pdf` y nombre del archivo), la separación de roles y el panel de administración: ocupación, detalle, cambio de cupo que atiende la fila, creación de cursos, secciones y alumnos con sus validaciones.
- `controller/PaginasTest` recorre la demo por HTTP con una sesión iniciada y comprueba que los enlaces mal formados (sección no numérica o faltante, estudiante inexistente, método incorrecto, ruta desconocida) muestran una página amable con el código adecuado y nunca un error 500.
- `arquitectura/ArquitecturaTest` (ArchUnit) falla si una clase se salta una capa: los controladores no usan repositorios ni JDBC, el modelo no depende de Spring ni de otras capas, las excepciones solo conocen el modelo y no hay ciclos entre paquetes.
- JaCoCo mide la cobertura durante `verify` y la build falla si la cobertura de líneas baja de 85 % (propiedad `cobertura.minima` del `pom.xml`). Reporte: `target/site/jacoco/index.html`.
- `service/VerificacionAcademicaServiceTest` y `controller/ServicioExternoCaidoTest` cubren reintento, timeout, circuit breaker y el 503 de punta a punta; `model/SeccionTest` cubre el invariante de cupos.

## Funciones del portal

**Estudiante**
- **Oferta y matrícula** con control de cupos concurrente (ver contratos en `docs/tecnica`).
- **Lista de espera:** si una sección está llena aparece "Unirme a la lista de espera". Al entrar se validan ya las reglas que no dependen del cupo (prerrequisito, créditos, horario) y la verificación académica externa. Cuando alguien se retira, o el administrador aumenta el cupo, la vacante pasa **en la misma transacción** al primero de la fila que siga cumpliendo las reglas. Si alguien ya no las cumple (por ejemplo, ahora excedería sus créditos), sale de la fila con el motivo en su historial y la vacante pasa al siguiente. La oferta muestra cuántos esperan y el puesto del estudiante. Matricularse en otra sección del curso lo saca de la fila.
- **Historial** (`/historial`): matrículas, retiros y movimientos de la lista de espera con fecha y hora de Lima. Se escribe en la misma transacción que el cambio, así que nunca registra algo que se revirtió.
- **Constancia de matrícula en PDF** (`/constancia`): cursos, secciones, horarios, créditos y fecha de emisión. Se genera con OpenPDF desde una lectura consistente de la base; solo se ofrece si hay al menos una matrícula.
- **Mi cuenta:** datos y cambio de contraseña.

**Administrador** (`/admin`, rol `ADMIN`; un estudiante recibe 403 y viceversa)
- **Ocupación de cupos:** indicadores (alumnos, matrículas, secciones llenas, personas en espera) y ocupación por sección. El detalle de sección lista matriculados y la fila de espera en orden, y permite cambiar el cupo máximo (nunca por debajo de los matriculados; si aumenta, atiende la lista de espera).
- **Cursos y secciones:** crear cursos (con prerrequisito opcional) y secciones con su horario de teoría y práctica. Aparecen al instante en la oferta.
- **Alumnos:** registrar alumnos con código, nombre, correo y máximo de créditos. La cuenta queda sin activar y el alumno crea su contraseña desde "Activa tu cuenta". El listado muestra créditos y estado de la cuenta.

Los identificadores de lo que crea el administrador salen de secuencias (`seq_*`, desde 1000) para no chocar con los datos iniciales.

**Sin interbloqueos por diseño.** Todas las operaciones bloquean en el mismo orden: primero el estudiante y después la sección. La lista de espera ya tiene bloqueada la sección cuando busca al siguiente de la fila, así que lo bloquea con `FOR UPDATE SKIP LOCKED`: si en ese instante está ocupado en otra operación, no se le espera. La vacante queda **reservada para la fila** (nadie puede matricularse directo mientras haya gente esperando) y un barrido cada 30 segundos (`BarridoListaEspera`, configurable con `seccioncritica.espera.barrido`) la asigna. Como ninguna transacción espera en el orden inverso, no puede formarse un ciclo de esperas. El barrido es seguro con varias instancias porque cada sección se procesa con su fila bloqueada.

## Robustez

- Todas las excepciones terminan en `error.html` con un mensaje claro (`ManejadorErrores`); nunca se muestran trazas.
- Los rechazos por regla y la contención momentánea de la base vuelven al panel con un diálogo, sin modificar datos.
- Tiempos máximos: 5 s para obtener conexión, 5 s de espera por bloqueo y 10 s por transacción de matrícula. Una base lenta produce "intenta nuevamente", no una página colgada.
- El botón se desactiva al enviar para evitar matrículas dobles por clics repetidos; el servidor igual rechaza duplicados.

## Decisiones

- JDBC (`JdbcClient`) permite ver explícitamente los bloqueos `SELECT ... FOR UPDATE`.
- Todas las escrituras bloquean primero estudiante y luego sección, dentro de una transacción. Esto serializa reglas por estudiante y consumo de cupos por sección, y el orden fijo evita interbloqueos.
- La base aplica claves foráneas, unicidad de matrícula y límites de cupos (`CHECK`).
- El retiro elimina la matrícula activa; no se conserva historial de retiros en este prototipo.
- Cada sección tiene sesiones de teoría y práctica en la tabla `sesion`. Solo los cruces práctica–práctica bloquean la matrícula; los extremos contiguos no se consideran cruce. Se modela un solo período. No hay lista de espera ni integración externa.
- Spring Security con formulario propio (`/login`). El usuario es el código de estudiante (sin distinguir mayúsculas) y la contraseña se guarda como hash BCrypt en la tabla `cuenta`. Todos los formularios llevan token CSRF.
- El estudiante de cada operación sale de la sesión (`UsuarioSesion`), nunca de la URL: un estudiante no puede ver ni matricular a otro.
- **Primer acceso:** una cuenta sin contraseña (`clave_hash` nulo) no puede iniciar sesión; el login avisa que falta activarla. En `/activar` el estudiante pide un enlace a su correo institucional y crea su contraseña. Es el mismo mecanismo de un solo uso que la recuperación.
- **Bloqueo por intentos:** tras 5 contraseñas incorrectas seguidas la cuenta queda bloqueada 15 minutos, aunque luego se escriba la correcta. Un acceso correcto reinicia el contador y recuperar la contraseña levanta el bloqueo. El contador se actualiza en una sola sentencia SQL, así que funciona igual con varias instancias. Se configura con `seccioncritica.acceso.*`.
- **Mi cuenta (`/cuenta`):** muestra código y correo oculto y permite cambiar la contraseña. Exige la contraseña actual (una sesión abierta ajena no basta) y que la nueva sea distinta. Cada cambio envía un aviso al correo.
- La sesión vence a los 30 minutos sin actividad y el login lo explica. "Mantener la sesión iniciada" usa una cookie remember-me de 7 días firmada con `RECORDARME_CLAVE`; cambiar la contraseña la invalida. Cerrar sesión es un POST y borra la cookie de sesión.
- Recuperación de contraseña: el enlace vence en 30 minutos, es de un solo uso y pedir otro anula el anterior. Solo se guarda el SHA-256 del token y el UPDATE condicional que lo consume evita que dos pestañas lo usen a la vez. La respuesta es la misma exista o no el código, para no revelar qué cuentas están registradas.
- El prototipo no envía correos: `NotificadorRegistro` escribe el enlace en el registro de la aplicación y, en el perfil `demo`, la pantalla lo muestra. Para correo real basta otra implementación de `Notificador` con `spring-boot-starter-mail`.

## Estructura

| Paquete / carpeta | Contenido |
|---|---|
| `controller/` | `AccesoController` (login, activación y recuperación), `CuentaController` ("Mi cuenta"), `AdminController` (panel de administración), `MatriculaController` (oferta, matrícula, lista de espera, historial y constancia) y `ManejadorErrores` (`@ControllerAdvice`) |
| `seguridad/` | `SeguridadConfig` (Spring Security), `DetalleUsuarios`, `UsuarioSesion`, `AdministradorSesion`, `ControlIntentos` (bloqueo por intentos fallidos) y `AdministradorInicial` |
| `service/` | `MatriculaService` (transacciones y lista de espera), `AdminService`, `InicioService`, `ConstanciaService` (PDF), `CuentaService` (activación, recuperación y cambio de contraseña) y la verificación académica (`VerificadorEnrutado`: Strangler Fig entre el simulado y `VerificadorAcademicoHttp`) |
| `service/reglas/` | `ReglaMatricula` y sus 7 implementaciones (`CursoNoAprobado`, `UnaSeccionPorCurso`, `CupoDisponible`, `PrerrequisitoAprobado`, `LimiteDeCreditos`, `SinCruceDePracticas`, `DentroDelPlazo`). Las usan la matrícula, la lista de espera y la oferta |
| `repository/` | Una clase por agregado con el SQL (`EstudianteRepository`, `CuentaRepository`, `AdministradorRepository`, `CursoRepository`, `SeccionRepository`, `MatriculaRepository`, `EsperaRepository`, `HistorialRepository`) |
| `model/` | Records de dominio y de vista (`Estudiante`, `Curso`, `Seccion`, `Sesion`, `CursoOferta`, `EventoAgenda`, …) |
| `exception/` | `SeccionCriticaException` y sus subclases |
| `resources/` | Perfiles, `schema.sql`, `data.sql`, `data-demo.sql` (contraseñas de demostración), plantillas (`templates/`) y estilos (`static/`) |

## Pendientes

Migraciones versionadas, envío real de correos, reglas intercambiables (`ReglaMatricula`) y métricas de carga. La verificación académica externa ya cuenta con timeout, reintentos y circuit breaker en v1.0. La licencia Apache 2.0 está en [`LICENSE`](../LICENSE).
