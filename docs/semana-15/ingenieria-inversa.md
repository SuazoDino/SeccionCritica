# Ingeniería inversa de SeccionCritica

La revisión vigente es `42f4fbc5db3efc990bdf3d7207642bc3ce93c8dd`. Las rutas y líneas de las secciones de diseño corresponden a esa revisión. Las referencias históricas identifican su propio commit. Los contratos se recuperaron por inspección del código, SQL, pruebas y diffs.

## Arquitectura recuperada

El prototipo es un monolito Spring Boot con Java 21, MVC y Thymeleaf. Spring Security protege los flujos de estudiante y administración. Los controladores reciben formularios, obtienen la identidad de la sesión y delegan en servicios. Los repositorios JDBC ejecutan SQL sobre H2 o PostgreSQL según el perfil. La separación de consultas y comandos existe dentro del mismo proceso y base de datos. [POM](../../Prototipo/pom.xml#L7) · [Seguridad](../../Prototipo/src/main/java/pe/uni/seccioncritica/seguridad/SeguridadConfig.java#L23) · [Controlador](../../Prototipo/src/main/java/pe/uni/seccioncritica/controller/MatriculaController.java#L96-L131)

| Componente | Responsabilidad y dependencias directas |
|---|---|
| MatriculaService | Fachada de matrícula y espera. Valida IDs, coordina verificación académica y comandos, y consulta estudiantes, cursos, secciones, matrículas, esperas e historial. Para la oferta usa Solicitudes y ReglasMatricula dentro de una transacción de lectura. [Dependencias y oferta](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaService.java#L33-L107) |
| MatriculaCommandService | Ejecuta las mutaciones de matrícula, cupo, espera e historial. Depende de los repositorios de estudiantes, secciones, matrículas, esperas e historial, además de Solicitudes y ReglasMatricula. [Dependencias](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java#L26-L49) |
| ReglasMatricula | Evalúa una Solicitud mediante una lista ordenada de ReglaMatricula. Spring configura la regla de plazo y el reloj usa America/Lima. La composición de solicitudes y las consultas se realizan en Solicitudes. [Reglas](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/ReglasMatricula.java#L18-L60) · [Solicitudes](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/Solicitudes.java#L21-L58) |
| AdminService | Consulta ocupación, cursos y alumnos, valida y crea cursos, secciones y alumnos. Usa repositorios de secciones, cursos, estudiantes, cuentas, matrículas y esperas. Delega el cambio de cupo en MatriculaCommandService, que también atiende la fila. [Código](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/AdminService.java#L39-L132) |

```mermaid
flowchart TD
    MC[MatriculaController] --> MS[MatriculaService]
    AC[AdminController] --> AS[AdminService]
    B[BarridoListaEspera] --> MS
    MS --> V[VerificacionAcademicaService]
    V --> VR[VerificadorEnrutado]
    VR --> HTTP[VerificadorAcademicoHttp]
    VR --> DEMO[VerificadorAcademicoDemo]
    MS --> CMD[MatriculaCommandService]
    AS --> CMD
    MS --> S[Solicitudes]
    CMD --> S
    MS --> R[ReglasMatricula]
    CMD --> R
    R --> RI[Implementaciones de ReglaMatricula]
    MS --> JDBC[Repositorios JDBC]
    AS --> JDBC
    CMD --> JDBC
    S --> JDBC
    JDBC --> DB[(H2 o PostgreSQL)]
```

## Flujos y contratos

| Operación | Entrada y precondiciones | Éxito y rechazo |
|---|---|---|
| Matrícula directa | `POST /matricular`. IDs positivos, verificación académica favorable, estudiante, sección y curso existentes, y reglas satisfechas. Las vacantes de una sección con fila se reservan a esa fila. | Una matrícula para el par, cupo −1, eliminación de esperas del alumno en ese curso y registro `MATRICULA`. Un rechazo de reglas no realiza esas escrituras. Los fallos que salen de la transacción y activan rollback revierten el conjunto. |
| Retiro | `POST /retirar`. IDs positivos, estudiante y sección existentes, matrícula activa. El flujo omite la verificación académica. | Elimina la matrícula, libera un cupo y registra `RETIRO`. En la misma transacción intenta reasignar, de modo que el cupo final puede consumirse ahí mismo. Un segundo retiro del mismo par sin una nueva matrícula se rechaza antes de liberar cupo. |
| Ingreso a espera | `POST /espera`. IDs positivos, verificación académica favorable, estudiante, sección y curso existentes. La sección está agotada o ya tiene fila. El estudiante carece de otra espera del mismo curso y cumple las reglas aplicables sin exigir cupo. | Inserta en la fila y registra `ESPERA`, sin matricular ni consumir cupo. Si hay una vacante sin fila, ya existe espera del curso o falla una regla, el comando rechaza antes de insertar. |

Evidencia del flujo y sus postcondiciones. [Controlador](../../Prototipo/src/main/java/pe/uni/seccioncritica/controller/MatriculaController.java#L96-L131) · [Fachada](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaService.java#L115-L157) · [Validación de IDs](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaService.java#L182-L185) · [Comandos](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java#L66-L114) · [Escrituras del alta](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java#L190-L195)

La precedencia vigente es plazo cuando está habilitado, curso no aprobado, una sección por curso, cupo, prerrequisito, límite de créditos y ausencia de cruce práctica–práctica. La oferta puede mostrar otro impedimento con prioridad sobre la falta de cupo. En la asignación desde espera se reevalúan las reglas locales y se exige vacante. [Precedencia](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/ReglasMatricula.java#L21-L60) · [Cupo por origen](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/CupoDisponible.java#L11-L21)

```mermaid
sequenceDiagram
    actor E as Estudiante
    participant C as MatriculaController
    participant M as MatriculaService
    participant V as VerificacionAcademicaService
    participant W as MatriculaCommandService
    participant S as Solicitudes
    participant R as ReglasMatricula
    participant P as Repositorios JDBC
    E->>C: POST /matricular con sección
    C->>M: matricular con ID de sesión y sección
    M->>M: Validar IDs positivos
    M->>V: verificar estudiante
    alt Rechazo académico o falla de verificación
        V-->>M: Excepción
        M-->>C: Propaga rechazo
    else Verificación favorable
        V-->>M: Verificación completada
        M->>W: matricular
        Note over W,P: Transacción de escritura con timeout de 10 s
        W->>P: Bloquear estudiante y luego sección
        W->>S: Construir contexto y solicitud DIRECTA
        S->>P: Leer estado para reglas
        S-->>W: Solicitud
        W->>R: exigir solicitud
        alt Reglas satisfechas
            R-->>W: Continúa
            W->>P: Insertar matrícula, reducir cupo, limpiar espera y registrar historial
            W-->>M: Retorno tras confirmar en el flujo normal
            M-->>C: Matrícula confirmada
        else Impedimento
            R-->>W: Excepción de dominio
            W-->>M: Propaga tras rollback
            M-->>C: Propaga rechazo
        end
    end
```

## Límites transaccionales y orden real de bloqueo

- **Alta y retiro.** El comando tiene `@Transactional(timeout = 10)`. Ambos toman `FOR UPDATE` de estudiante y luego de sección. La verificación del alta se efectúa antes de ingresar al comando. El bloqueo de estudiante serializa las decisiones de créditos y horario en estos flujos. El de sección serializa el consumo de cupos. [Comandos](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java#L66-L95) · [SQL estudiante](../../Prototipo/src/main/java/pe/uni/seccioncritica/repository/EstudianteRepository.java#L24-L27) · [SQL sección](../../Prototipo/src/main/java/pe/uni/seccioncritica/repository/SeccionRepository.java#L15-L22)
- **Ingreso y salida de espera.** Cada comando tiene timeout de 10 s. El ingreso toma el bloqueo explícito de estudiante y usa `secciones.buscar`, una lectura sin `FOR UPDATE`. La salida también bloquea explícitamente al estudiante. Esta descripción se refiere a los bloqueos explícitos del flujo Java y SQL. [Comandos de espera](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java#L102-L123) · [Consulta de sección](../../Prototipo/src/main/java/pe/uni/seccioncritica/repository/SeccionRepository.java#L15-L22)
- **Reasignación.** Retiro, cambio de cupo y barrido llaman al mismo método privado con la sección bloqueada. El primero de la cola se elige por ID ascendente. Se intenta bloquear a ese estudiante mediante `FOR UPDATE SKIP LOCKED`. Si no está disponible, el ciclo se detiene y deja la vacante reservada para un barrido posterior. Si está disponible, se quita de la cola, se reevalúa y se registra `ASIGNADA` o `DESCARTADA`; luego se puede continuar. El barrido llama al comando transaccional por sección. [Comandos](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java#L129-L187) · [SQL FIFO](../../Prototipo/src/main/java/pe/uni/seccioncritica/repository/EsperaRepository.java#L48-L51) · [SQL SKIP LOCKED](../../Prototipo/src/main/java/pe/uni/seccioncritica/repository/EstudianteRepository.java#L60-L67) · [Barrido por sección](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaService.java#L164-L173)
- **Consultas e invariantes.** La oferta declara lectura transaccional. SQL acota el cupo disponible y exige una clave compuesta para la matrícula. Créditos y cruces se comprueban con reglas de aplicación sobre el estado leído. [Oferta](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaService.java#L73-L89) · [Esquema](../../Prototipo/src/main/resources/schema.sql#L29-L47) · [Reglas](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/reglas/ReglasMatricula.java#L28-L44)

## Diferencias comprobadas con el contrato técnico anterior

| Documentación | Código en 42f4fbc |
|---|---|
| El orden estudiante → sección se presenta como general para las escrituras. [Contrato](../tecnica/contratos-matricula-y-concurrencia.md#L61-L65) | Aplica al alta y retiro. El ingreso a espera consulta la sección sin bloqueo explícito. La reasignación empieza con la sección bloqueada y usa un intento sin espera para el candidato. |
| La postcondición del retiro afirma que aumenta el cupo disponible en uno. [Contrato](../tecnica/contratos-matricula-y-concurrencia.md#L35-L43) | El incremento es intermedio cuando hay reasignación inmediata. El estado final resulta de liberar la vacante y atender la fila en la misma transacción. |
| El listado de reglas empieza con curso aprobado. Las postcondiciones del alta describen matrícula, cupo y datos derivados. [Contrato](../tecnica/contratos-matricula-y-concurrencia.md#L14-L26) | El plazo puede preceder a todas las reglas. La verificación académica sucede antes de la transacción. La inscripción limpia las esperas del curso y registra historial. |

## Intención histórica verificada

- **`1b4be6af8631d990deb2a0791a86aa120d4bb56c`.** El diff contra su padre sustituye el bloqueo bloqueante del candidato por `bloquearSiLibre`, añade `SKIP LOCKED`, conserva la prioridad de la fila con una guarda en el alta directa y añade el barrido programado. También incorpora una prueba concurrente del candidato ocupado. El mensaje y el parche sustentan la intención de eliminar la espera inversa entre las dos rutas y recuperar la asignación diferida sin saltar al primero. Evidencia en ese SHA: `Prototipo/src/main/java/pe/uni/seccioncritica/service/MatriculaCommandService.java:67–82,165–184`, `repository/EstudianteRepository.java:59–67` y `service/BarridoListaEspera.java:13–29` bajo el mismo paquete; prueba `Prototipo/src/test/java/pe/uni/seccioncritica/service/ReglasMatriculaTestBase.java:258–292`.
- **`88604fbbd23920e4f44c41369dff468597256df9`.** El diff incorpora reglas polimórficas compartidas y Solicitudes para cargar el contexto. La reserva de vacantes pasa a CupoDisponible. El adaptador HTTP y VerificadorEnrutado habilitan transición T1 simulado, T2 por porcentaje determinista de ID y T3 HTTP. La resiliencia excluye el rechazo académico de reintentos y circuito. El workflow de esa revisión incorpora la espera de la puerta SonarCloud condicionada al token. Evidencia en ese SHA bajo `Prototipo/src/main/java/pe/uni/seccioncritica/service/`: `reglas/ReglasMatricula.java:21–60`, `reglas/CupoDisponible.java:11–21`, `VerificadorEnrutado.java:29–55` y `VerificacionAcademicaService.java:37–64`. Para SonarCloud, `.github/workflows/ci.yml:47–50`.

**Inferencia.** Las reglas compartidas reducen la probabilidad de que oferta y escritura diverjan por duplicación. El enrutamiento por porcentaje permite una migración gradual; el código por sí solo no demuestra que esa migración se haya activado.

**Evidencia insuficiente.** El repositorio fija un valor predeterminado para el porcentaje de HTTP. Haría falta la configuración efectiva de un despliegue para determinar su fase. El parche y las pruebas respaldan el caso específico de bloqueo inverso, sin demostrar ausencia universal de interbloqueos. En esta etapa se inspeccionaron las pruebas sin ejecutarlas. [Configuración](../../Prototipo/src/main/resources/application.properties#L32-L35) · [Caso de concurrencia](../../Prototipo/src/test/java/pe/uni/seccioncritica/service/ReglasMatriculaTestBase.java#L259-L297)
