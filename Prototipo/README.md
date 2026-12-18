# Sección Crítica · Prototipo local

Motor de matrícula para el período de demostración 2026-II. Java 21, Spring Boot 4.1.3, Thymeleaf y Spring JDBC. Interfaz responsive con CSS propio, sin compilación de frontend.

## Ejecutar ahora

Requisito: JDK 21. El wrapper descarga Maven 3.9 la primera vez.

```powershell
Set-Location C:\SeccionCritica\Prototipo
.\mvnw.cmd spring-boot:run
```

Abre http://localhost:8080. El perfil predeterminado `local` muestra **lo mismo que producción**: el plan de Ingeniería de Software y la oferta 2027-I de 8.º ciclo (ver "Plan de estudios en producción"), con alumnos de 8.º ciclo que ya aprobaron hasta 7.º y 24 créditos como máximo. Usa H2 en memoria con compatibilidad PostgreSQL. Los datos se reinician al detener la aplicación. La aplicación abre directamente en el inicio de sesión. Cuentas de prueba (la pantalla no las muestra, como en un portal real):

| Código | Estudiante | Contraseña |
|---|---|---|
| `20230001A` | Ana Torres | `Matricula2026` |
| `20230002B` | Luis Ramos | `Matricula2026` |
| `20230003C` | María Flores | `Matricula2026` |
| `20230006F` | Carla Ríos | sin activar: prueba el primer acceso con "Activa tu cuenta" |
| `admin` | Coordinación académica (administrador) | `Matricula2026` |

El perfil `demo` (`"-Dspring-boot.run.profiles=demo"`) conserva el catálogo pequeño de la demostración clásica (Programación I, Estructuras de datos…) que usan los pasos de "Demostración" y todas las pruebas automáticas (`pom.xml` fija `spring.profiles.default=demo` al ejecutarlas).

La contraseña `Matricula2026` solo existe en los perfiles `local` y `demo` (`data-demo.sql`). Con cualquier otro perfil las cuentas empiezan **sin activar** y cada estudiante crea su contraseña con el enlace que recibe en su correo.

## PostgreSQL

Inicia Docker y define una contraseña local antes de levantar la base:

```powershell
Copy-Item .env.example .env
$env:DB_PASSWORD='elige-una-clave-local'
docker compose up -d db
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=postgres"
```

Así las cuentas quedan sin activar, como en producción. Sin servidor de correo el enlace no se envía ni se escribe en el registro (lleva un token que da acceso a la cuenta): para verlo en pantalla agrega `--seccioncritica.demo=true`, o configura Brevo como en "Despliegue". Para usar PostgreSQL con las cuentas y la contraseña de demostración, activa los dos perfiles en este orden: `"-Dspring-boot.run.profiles=demo,postgres"`.

En la nube, el primer administrador se crea al arrancar con `ADMIN_USUARIO` y `ADMIN_CLAVE` (mínimo 12 caracteres). Solo se crea si no existe, así que las variables pueden quedarse configuradas.

Otras variables: `APLICAR_PLAZO_MATRICULA=true` hace que, mientras la coordinación no guarde un calendario desde el panel, la matrícula abra y cierre en las fechas de `application.properties` (con `false`, el valor de la demo, queda abierta); una vez guardado, manda lo que esté en la base; `VERIFICACION_ACADEMICA_URL` y `VERIFICACION_ACADEMICA_PORCENTAJE` (0–100) llevan una parte de los estudiantes al sistema académico real (Strangler Fig, ver el informe de la Semana 12).

También se admiten `DB_URL`, `DB_USER`, `PORT`, `URL_PUBLICA` (base de los enlaces de activación y recuperación) y `RECORDARME_CLAVE` (firma de la cookie "Mantener la sesión iniciada"; fíjala en la nube para que sobreviva reinicios y sirva en todas las instancias). El esquema se crea si no existe, y los datos iniciales se insertan por identificador sin reponer cupos consumidos. El volumen de Docker conserva la información. `schema.sql` elimina las columnas de horario que versiones anteriores guardaban en `seccion`; para cambios futuros conviene incorporar una herramienta de migraciones (Flyway).

## Antes de una demostración en vivo

1. `.\mvnw.cmd test` debe terminar sin fallos.
2. `.\mvnw.cmd -DskipTests package` y ejecutar `java -jar target/seccion-critica-1.0.0.jar`: arranca más rápido que `spring-boot:run` y no depende de Maven.
3. Comprobar http://localhost:8080/actuator/health → `{"status":"UP"}`.
4. Con H2 basta reiniciar la aplicación para volver a los datos iniciales. Con PostgreSQL: `docker compose down -v` y volver a levantar.
5. Sin internet la página funciona igual: solo cambia la tipografía por la del sistema.

## Despliegue (Render + Brevo, gratis)

**Render** ejecuta la aplicación desde el `Dockerfile` y le crea su base PostgreSQL; **Brevo** envía los correos por su API HTTP (Render gratis bloquea SMTP). Ninguno pide tarjeta. El `Dockerfile` sirve igual en Railway, Azure Container Apps o cualquier servidor con Docker.

El perfil `prod` (lo activa el `Dockerfile`) usa PostgreSQL, carga el **plan de estudios de Ingeniería de Software** (`data-plan-software.sql`, sin Ana, Luis ni `admin/Matricula2026`), marca la cookie de sesión como `Secure` y respeta el HTTPS del proxy. Toma la dirección pública de `RENDER_EXTERNAL_URL` (la pone Render) o de `URL_PUBLICA`.

1. **Brevo** (brevo.com): en *Senders* agrega y verifica el correo remitente (por ejemplo un Gmail tuyo); en *SMTP & API → API keys* genera una clave. El plan gratis envía 300 correos al día.
2. **Render** (render.com): entra con GitHub, *New → Blueprint* y elige este repositorio. `render.yaml` crea la base y el servicio y los conecta; solo pide tres valores: `ADMIN_CLAVE` (12 caracteres o más), `BREVO_API_KEY` y `CORREO_REMITENTE`. *Apply* y espera unos 10 minutos.
3. Abre la dirección del servicio, entra con `coordinacion` / tu `ADMIN_CLAVE`, revisa el calendario y registra a los alumnos (código como `20231324K`, correo `@uni.pe` o `@gmail.com`): a cada uno le llega el enlace para crear su contraseña (vence en 72 horas; si se vence, lo piden otra vez en "Activa tu cuenta" o lo reenvías desde su ficha).

**La base gratuita de Render vence a los 30 días.** Para algo permanente crea una base en **Neon** (neon.tech, región *AWS US East*, sin *Connection pooling*) y define en Render `DB_URL=jdbc:postgresql://ep-xxxx.us-east-1.aws.neon.tech/neondb?sslmode=require`, `DB_USER` y `DB_PASSWORD`: tienen prioridad sobre la base de Render.

| Variable | Valor |
|---|---|
| `ADMIN_USUARIO`, `ADMIN_CLAVE` | Primer administrador (`coordinacion` por omisión; clave de 12 caracteres o más) |
| `BREVO_API_KEY`, `CORREO_REMITENTE` | Clave de Brevo y remitente verificado. Sin ellos la aplicación no arranca |
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD` | Los llena Render desde su base |
| `DB_URL` | Opcional: base externa completa (Neon), en formato `jdbc:postgresql://…?sslmode=require` |
| `URL_PUBLICA` | Opcional fuera de Render (o con dominio propio): dirección con `https://`, sin `/` final |
| `CORREO_REMITENTE_NOMBRE` | Nombre que ve el alumno, por ejemplo `Matrícula UNI` |
| `CORREO_DOMINIO` | `uni.pe,gmail.com`: dominios permitidos para los alumnos, separados por comas; el panel rechaza los demás |
| `RECORDARME_CLAVE` | La genera Render; mantiene válida "Mantener la sesión iniciada" tras reinicios |

**Antes de entregar las cuentas:** registra primero tu propio alumno y comprueba que el correo llega a tu bandeja `@uni.pe` (revisa *Spam* u *Otros*). El plan gratis de Render **se duerme tras 15 minutos sin visitas** y tarda cerca de un minuto en despertar: ábrelo unos minutos antes de la prueba.

**Si algo falla**, en *Logs* de Render: `Could not resolve placeholder` (falta una variable), `evento=correo_fallido` (clave de Brevo o remitente sin verificar), `Connection refused` o `password authentication failed` (revisa `DB_URL`, `DB_USER`, `DB_PASSWORD`).

Probar la imagen en tu máquina, igual que en Render:

```bash
docker build -t seccion-critica .
docker run -p 8080:8080 -e DB_URL=... -e DB_USER=... -e DB_PASSWORD=... \
  -e URL_PUBLICA=http://localhost:8080 -e ADMIN_USUARIO=coordinacion -e ADMIN_CLAVE=una-clave-larga seccion-critica
```

### Plan de estudios en producción

`data-plan-software.sql` (generado del PDF en `docs/`) carga los 63 cursos obligatorios de los 10 ciclos y los 25 electivos, con su ciclo y prerrequisito. La oferta del período **2027-I** es para alumnos que pasan a **8.º ciclo**: los 6 cursos del ciclo (18 créditos; secciones A por la mañana y B por la tarde, cupo 8) y los 13 electivos que ya habilita haber aprobado hasta el 7.º ciclo (una sección, cupo 5). Con **24 créditos** como máximo, un alumno lleva su ciclo completo y dos electivos.

- Al registrar un alumno, el formulario propone ciclo 8 y 24 créditos, y se le dan por aprobados los obligatorios de los ciclos anteriores (alumno regular).
- Solo bloquea el cruce **entre prácticas**; teoría con teoría o con práctica se permite. Algunos electivos cruzan prácticas a propósito (SI807 y SW112 el miércoles 19–21, SI902 y SW113 el jueves 19–21, SW130 con HU801 A).
- Los horarios no están en el plan: son una propuesta que se cambia desde *Cursos y secciones*.
- El sistema guarda un prerrequisito por curso: si el plan pide dos, se usa el del ciclo más avanzado. El código SI605 está repetido en el plan, así que el electivo Arquitectura Empresarial es SI605E. SW111 pide SW-118, que no existe, y queda sin prerrequisito ni sección.
- Si la base ya tenía el catálogo de demostración, al arrancar se desactiva (no se borra).

## Demostración

Con el perfil `demo` (catálogo pequeño):

1. Ana: matricular Construcción de software (una sola vacante).
2. Cerrar sesión, ingresar como Luis e intentar el mismo curso: rechazo por cupo.
3. Ana: retirar el curso; Luis puede matricularlo después.
4. Luis: Estructuras de datos exige Programación I aprobada (aparece al final de la oferta, en "Aún no puedes llevar", con el motivo).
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
- `service/NotificadorBrevoTest` envía contra un servidor de Brevo simulado: destinatario, remitente, asunto, enlace y nombre escapados en el HTML, que el correo salga recién al confirmarse la transacción, que un enlace que no sale se informe y que un aviso que falla no revierta el cambio de contraseña. `AdminServiceCorreoTest` prueba el dominio obligatorio (`@uni.pe`) y `CuentaServiceTest` que la activación dure 72 horas y la recuperación 30 minutos.
- `controller/AccesoTest` también comprueba que cada página envía las cabeceras de seguridad (CSP sin `unsafe-eval`, `frame-ancestors`, `nosniff`, `Permissions-Policy`, COOP).
- `controller/PlanSoftwareTest` carga el plan real en una base propia: 63 obligatorios y 25 electivos, un alumno de 8.º ciclo registrado desde el panel recibe 46 cursos aprobados y ve exactamente los 19 cursos esperados, puede llevar su ciclo completo en la mañana o en la tarde y completar 24 créditos con dos electivos (no 27), y solo el cruce entre prácticas bloquea.
- `controller/EstudianteFuncionesTest` recorre por HTTP el cambio de sección (y su rechazo), la lista de cursos no habilitados con su motivo, la página de avance y el contenido del `.ics` (fechas de la primera semana, regla semanal, CRLF). `service/HorarioIcsTest` prueba el escape, el plegado a 75 octetos sin partir una tilde y el primer día de cada clase.
- El cambio de sección también se prueba en `ReglasMatriculaTestBase` (H2 y PostgreSQL): mueve la vacante y el cupo, uno rechazado conserva la sección, valida origen y destino, el cruce no cuenta la sección propia pero sí otro curso, la vacante liberada pasa a la fila, y una **carrera** por la última vacante entre un cambio y una matrícula directa: gana exactamente uno y el estudiante que se cambia nunca queda sin sección.
- `controller/AdminGestionTest` recorre por HTTP la eliminación (solo de lo que nunca se usó), la exportación CSV (formato, puestos de espera y escape de fórmulas), la bitácora (usuario, detalle y que un cambio rechazado no se anote), la edición y desactivación de cursos, secciones y alumnos (con sus rechazos cuando hay alumnos dentro, prerrequisito circular, correo repetido y créditos por debajo de lo matriculado), que lo inactivo desaparezca de la oferta y no se pueda matricular, que un alumno desactivado no pueda iniciar sesión, el desbloqueo y reenvío de enlace, la apertura y cierre de la matrícula (incluido "según el calendario") y la matrícula excepcional, que vale con la matrícula cerrada pero respeta el prerrequisito.
- `controller/PaginasTest` recorre la demo por HTTP con una sesión iniciada y comprueba que los enlaces mal formados (sección no numérica o faltante, estudiante inexistente, método incorrecto, ruta desconocida) muestran una página amable con el código adecuado y nunca un error 500.
- `arquitectura/ArquitecturaTest` (ArchUnit) falla si una clase se salta una capa: los controladores no usan repositorios ni JDBC, el modelo no depende de Spring ni de otras capas, las excepciones solo conocen el modelo y no hay ciclos entre paquetes.
- JaCoCo mide la cobertura durante `verify` y la build falla si la cobertura de líneas baja de 85 % (propiedad `cobertura.minima` del `pom.xml`). Reporte: `target/site/jacoco/index.html`.
- `service/VerificacionAcademicaServiceTest` y `controller/ServicioExternoCaidoTest` cubren reintento, timeout, circuit breaker y el 503 de punta a punta; `model/SeccionTest` cubre el invariante de cupos.

## Funciones del portal

**Estudiante**
- **Oferta y matrícula** con control de cupos concurrente (ver contratos en `docs/tecnica`).
- **Lista de espera:** si una sección está llena aparece "Unirme a la lista de espera". Al entrar se validan ya las reglas que no dependen del cupo (prerrequisito, créditos, horario) y la verificación académica externa. Cuando alguien se retira, o el administrador aumenta el cupo, la vacante pasa **en la misma transacción** al primero de la fila que siga cumpliendo las reglas. Si alguien ya no las cumple (por ejemplo, ahora excedería sus créditos), sale de la fila con el motivo en su historial y la vacante pasa al siguiente. La oferta muestra cuántos esperan y el puesto del estudiante. Matricularse en otra sección del curso lo saca de la fila.
- **Cambio de sección sin perder la vacante:** si ya está en un curso, la oferta marca con "Cambiarme a esta sección" las otras secciones a las que puede pasar. El cambio es **una sola transacción**: bloquea al estudiante y las dos secciones (en orden de id, para no formar ciclos con otro cambio en sentido contrario), evalúa las reglas como si no estuviera en el curso (su propia sección no cuenta como cruce ni sus créditos se suman dos veces), toma la nueva vacante y libera la anterior, que pasa a la lista de espera de esa sección. Si la nueva se llenó o ya no cumple alguna regla, no cambia nada y conserva su sección. El historial lo anota como "Cambio de sección · Desde la sección A".
- **Cursos que aún no puede llevar:** al final de la oferta aparecen los cursos que se dictan este período pero cuyo prerrequisito falta aprobar, con el motivo ("Requiere aprobar CC101 · Programación I"). Antes simplemente no aparecían.
- **Mi avance** (`/avance`): cursos aprobados, en curso y pendientes (los que ya puede llevar y los bloqueados con su motivo), con créditos y una barra del porcentaje aprobado y el que tendrá al terminar el período.
- **Horario al calendario** (`/horario.ics`): descarga el horario en iCalendar para Google Calendar, Outlook o el calendario del celular. Cada clase es un evento semanal (16 semanas) desde la fecha de inicio de clases del calendario académico, en hora de Lima, con el texto escapado y las líneas plegadas como pide el estándar (RFC 5545).
- **Historial** (`/historial`): matrículas, retiros y movimientos de la lista de espera con fecha y hora de Lima. Se escribe en la misma transacción que el cambio, así que nunca registra algo que se revirtió.
- **Constancia de matrícula en PDF** (`/constancia`): cursos, secciones, horarios, créditos y fecha de emisión. Se genera con OpenPDF desde una lectura consistente de la base; solo se ofrece si hay al menos una matrícula.
- **Mi cuenta:** datos y cambio de contraseña.

**Administrador** (`/admin`, rol `ADMIN`; un estudiante recibe 403 y viceversa)
- **Ocupación de cupos:** indicadores (alumnos, matrículas, secciones llenas, personas en espera) y ocupación por sección. El detalle de sección lista matriculados y la fila de espera en orden, y permite cambiar el cupo máximo (nunca por debajo de los matriculados; si aumenta, atiende la lista de espera).
- **Cursos y secciones:** crear cursos (con prerrequisito opcional) y secciones con su horario de teoría y práctica. Aparecen al instante en la oferta.
- **Alumnos:** registrar alumnos con código, nombre, correo y máximo de créditos. La cuenta queda sin activar y el alumno crea su contraseña desde "Activa tu cuenta". El listado muestra créditos y estado de la cuenta.
- **Editar y desactivar** cursos, secciones y alumnos. Nada se borra: se desactiva, y solo si no tiene matriculados ni lista de espera, para que el historial y las constancias sigan apuntando a filas que existen. Lo inactivo sale de la oferta y la matrícula lo rechaza aunque alguien envíe el formulario a mano; un alumno desactivado no puede iniciar sesión. El código de un curso o alumno no cambia. Los créditos de un curso y el horario de una sección solo cambian si nadie está dentro (cambiarían el límite de créditos o crearían cruces que la matrícula nunca aceptó), y un prerrequisito que forme un ciclo se rechaza. Las comprobaciones se hacen con las mismas filas bloqueadas que usa la matrícula.
- **Ficha del alumno** (`/admin/alumnos/{id}`): cursos, créditos, listas de espera, historial y estado de la cuenta. Desde ahí se editan sus datos y su máximo de créditos (nunca por debajo de lo matriculado), se reenvía el enlace de activación o de cambio de contraseña, se desbloquea la cuenta y se le matricula o retira en casos excepcionales. La matrícula excepcional pasa por la verificación académica y por las mismas reglas y bloqueos que la del alumno (cupo, lista de espera, prerrequisito, créditos, cruces); solo no exige que la matrícula esté abierta. El historial la anota como "Por la coordinación académica".
- **Eliminar** solo lo que nunca se usó: un curso, sección o alumno creado por error, sin matrículas, esperas ni historial (un curso, además, que no sea prerrequisito de otro ni esté aprobado por nadie; un alumno sin cursos aprobados). Lo demás solo se desactiva, porque borrarlo dejaría historiales y constancias apuntando a la nada. El botón solo aparece cuando se puede, y la comprobación se repite con las filas bloqueadas al eliminar.
- **Exportar a CSV** la lista de matriculados y de espera de una sección (`/admin/secciones/{id}/lista.csv`) o de todas (`/admin/matriculas.csv`), con el puesto en la fila. UTF-8 con BOM y punto y coma, para que Excel en español lo abra con tildes y columnas. Una celda que empiece con `=`, `+`, `-` o `@` se precede de un apóstrofo para que Excel no la ejecute como fórmula (inyección CSV).
- **Bitácora** (`/admin/bitacora`): quién cambió qué y cuándo (cursos, secciones, cupos, alumnos, cuentas, matrículas excepcionales y calendario), con búsqueda y filtro por tipo. Se escribe en la misma transacción que el cambio, así que un cambio rechazado o revertido no deja rastro. La matrícula excepcional es la excepción: pasa antes por la verificación académica externa, que no puede ir dentro de una transacción, y se anota al confirmarse.
- **Calendario** (`/admin/calendario`): la matrícula puede estar *según el calendario* (abre y cierra sola en sus fechas), *abierta* o *cerrada*, y se editan las fechas que el alumno ve en su inicio. Se guarda en la tabla `calendario` y lo aplica la regla `DentroDelPlazo`. Cerrar no retira a nadie: los retiros siguen permitidos y quien ya esperaba en una fila sigue recibiendo vacantes.

**Modo oscuro automático.** La página sigue el tema del sistema operativo (Windows, macOS, Linux, Android, iOS) con `prefers-color-scheme`, sin botón ni JavaScript. `oscuro-app.css` y `oscuro-matricula.css` se **generan** desde `app.css` y `matricula.css` con `python3 herramientas/modo_oscuro.py` (invierte la luminosidad de cada color conservando su tono). Hay que volver a ejecutarlo si cambian los colores. Los retoques a mano van en `oscuro-ajustes.css`. En modo claro estos archivos no tienen ningún efecto.

Los identificadores de lo que crea el administrador salen de secuencias (`seq_*`, desde 1000) para no chocar con los datos iniciales.

**Sin interbloqueos por diseño.** Todas las operaciones bloquean en el mismo orden: primero el estudiante y después la sección. La lista de espera ya tiene bloqueada la sección cuando busca al siguiente de la fila, así que lo bloquea con `FOR UPDATE SKIP LOCKED`: si en ese instante está ocupado en otra operación, no se le espera. La vacante queda **reservada para la fila** (nadie puede matricularse directo mientras haya gente esperando) y un barrido cada 30 segundos (`BarridoListaEspera`, configurable con `seccioncritica.espera.barrido`) la asigna. Como ninguna transacción espera en el orden inverso, no puede formarse un ciclo de esperas. El barrido es seguro con varias instancias porque cada sección se procesa con su fila bloqueada.

## Robustez

- Todas las excepciones terminan en `error.html` con un mensaje claro (`ManejadorErrores`); nunca se muestran trazas.
- Los rechazos por regla y la contención momentánea de la base vuelven al panel con un diálogo, sin modificar datos.
- Tiempos máximos: 5 s para obtener conexión, 5 s de espera por bloqueo y 10 s por transacción de matrícula. Una base lenta produce "intenta nuevamente", no una página colgada.
- El botón se desactiva al enviar para evitar matrículas dobles por clics repetidos; el servidor igual rechaza duplicados.
- Las acciones importantes (matricularse, unirse o salir de la lista de espera, retirarse y cambiar un cupo) piden confirmación con un diálogo que resume la acción; las que deshacen algo usan botón rojo. Los resultados se muestran como avisos flotantes. Se usa SweetAlert2 11.26.28 (MIT), servido desde `static/vendor/` para no depender de internet; si no cargara, la página sigue funcionando con los avisos del servidor y el `confirm()` del navegador.

## Seguridad

- **Acceso:** contraseñas con BCrypt; la cuenta se bloquea 15 minutos tras 5 intentos fallidos; enlaces de activación y recuperación de un solo uso, guardados como hash (72 horas y 30 minutos); "olvidé mi contraseña" responde igual exista o no el código. Roles separados (`/admin` solo `ADMIN`).
- **Navegador:** CSRF en todos los formularios; cookie de sesión `HttpOnly`, `SameSite=Lax` y `Secure` en producción; Content-Security-Policy sin scripts inline ni `eval` (`script-src 'self'`), `frame-ancestors 'none'`, `X-Frame-Options: DENY`, `nosniff`, `Referrer-Policy: same-origin` (el token de recuperación no sale del sitio), `Permissions-Policy` y `Cross-Origin-Opener-Policy`. Ninguna página muestra trazas ni mensajes internos.
- **Datos:** SQL siempre parametrizado; HTML escapado por Thymeleaf; CSV protegido contra inyección de fórmulas; el correo escapa nombre y enlace. Público solo `/actuator/health`; `/actuator/metrics` exige rol de administrador.
- **Producción:** sin cuentas de prueba; el administrador sale de variables de entorno (12 caracteres o más); la aplicación no arranca sin `URL_PUBLICA`; la imagen corre sin privilegios (UID 10001) y sus imágenes base están fijadas por digest.
- **Cadena de suministro (CI):** acciones de GitHub fijadas por SHA y checkout sin credenciales persistidas; OWASP Dependency-Check (falla con CVSS ≥ 7), SpotBugs con Find Security Bugs, SonarCloud, CodeQL (Java, Python y workflows) y Dependabot semanal para Maven, pip, Docker y acciones.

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
| `service/` | `MatriculaService` (transacciones y lista de espera), `AdminService`, `CalendarioAcademico` (apertura y fechas de matrícula), `Bitacora`, `ReporteService` (CSV), `InicioService`, `ConstanciaService` (PDF), `CuentaService` (activación, recuperación y cambio de contraseña) y la verificación académica (`VerificadorEnrutado`: Strangler Fig entre el simulado y `VerificadorAcademicoHttp`) |
| `service/reglas/` | `ReglaMatricula` y sus 7 implementaciones (`CursoNoAprobado`, `UnaSeccionPorCurso`, `CupoDisponible`, `PrerrequisitoAprobado`, `LimiteDeCreditos`, `SinCruceDePracticas`, `DentroDelPlazo`). Las usan la matrícula, la lista de espera y la oferta |
| `repository/` | Una clase por agregado con el SQL (`EstudianteRepository`, `CuentaRepository`, `AdministradorRepository`, `CursoRepository`, `SeccionRepository`, `MatriculaRepository`, `EsperaRepository`, `HistorialRepository`, `CalendarioRepository`, `BitacoraRepository`) |
| `model/` | Records de dominio y de vista (`Estudiante`, `Curso`, `Seccion`, `Sesion`, `CursoOferta`, `EventoAgenda`, …) |
| `exception/` | `SeccionCriticaException` y sus subclases |
| `resources/` | Perfiles, `schema.sql`, `data.sql`, `data-demo.sql` (contraseñas de demostración), plantillas (`templates/`) y estilos (`static/`) |

## Pendientes

Migraciones versionadas, reglas intercambiables (`ReglaMatricula`) y métricas de carga. La verificación académica externa ya cuenta con timeout, reintentos y circuit breaker en v1.0. La licencia Apache 2.0 está en [`LICENSE`](../LICENSE).
