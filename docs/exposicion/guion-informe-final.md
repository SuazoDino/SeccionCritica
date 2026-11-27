# Guion de exposición del informe final v1.0 — Sección Crítica

Reparto según las secciones de [`../informes/informe-final-v1.0.md`](../informes/informe-final-v1.0.md):

| Secciones | Quién | Tiempo aprox. |
|---|---|---|
| 1. Resumen ejecutivo · 2. Información general y alcance · 3. Arquitectura y tecnologías | Dino | ~4 min |
| 4. Construcción orientada a la verificación en adelante | Carlos | — |

Lo que va entre comillas se dice; lo que va entre **[corchetes]** se hace en pantalla.

---

## Apertura (~20 s)

**[Informe abierto en el encabezado]**

> "Buenos días, profesor. Somos Dino Suazo y Carlos Chavez, de Construcción de Software II, y presentamos el informe técnico final de la versión **v1.0 de Sección Crítica**, correspondiente al examen parcial. Yo voy a presentar las tres primeras secciones: el resumen, el alcance y la arquitectura. Desde la sección cuatro continúa Carlos."

## 1. Resumen ejecutivo (~1 min)

**[Sección 1]**

> "Sección Crítica es un prototipo web para gestionar la **matrícula con cupos limitados**. El problema central es que, en la apertura de matrícula, muchos estudiantes piden la misma vacante al mismo tiempo; sin control de concurrencia aparecen **sobrecupos**, porque dos transacciones leen la misma vacante libre y ambas la confirman."

> "Además del cupo, el sistema aplica las **reglas académicas**: prerrequisitos, cursos ya aprobados, límite de créditos y cruces de prácticas."

> "Técnicamente, la v1.0 es una aplicación **Spring Boot** con interfaz **Thymeleaf**, persistencia **JDBC** sobre **H2 y PostgreSQL**, transacciones con **bloqueo pesimista**, manejo centralizado de errores y una verificación académica simulada protegida con **timeout, reintentos y circuit breaker**."

> "El resultado comprobado: **37 pruebas, sin fallos, errores ni omitidas**, incluyendo pruebas contra un **PostgreSQL 17 real** levantado con Testcontainers."

> "Un punto clave: la garantía de la última vacante está en el **servidor y en la base de datos**. Lo que el estudiante ve en pantalla es solo informativo; nunca decide si hay cupo."

## 2. Información general y alcance real (~1 min)

**[Sección 2]**

> "La aplicación se ejecuta desde la carpeta `Prototipo` con **Java 21** y el **Maven Wrapper**, así que no hace falta instalar Maven. Las rutas principales están en `MatriculaController`: la oferta, mis matrículas, matricular y retirar. El acceso se hace con **inicio de sesión** desde `AccesoController`, de modo que la identidad del estudiante sale de la sesión autenticada."

> "Hablamos de **alcance real** porque solo listamos lo que está implementado y probado. Eso incluye:"

> "Uno, la consulta de oferta, secciones, sesiones, cupos y agenda. Dos, matrícula y retiro dentro de **transacciones**. Tres, las validaciones: curso aprobado, matrícula duplicada, cupo, prerrequisito, créditos y cruce práctica–práctica. Cuatro, el manejo amigable de entradas inválidas, recursos inexistentes y errores de infraestructura. Cinco, la verificación académica simulada con resiliencia. Y seis, las pruebas de páginas, reglas y concurrencia en H2 y PostgreSQL."

## 3. Arquitectura y tecnologías (~1.5 min)

### 3.1 Arquitectura implementada

**[Diagrama de la sección 3.1]**

> "La arquitectura es un **monolito web modular** organizado en capas."

> "Arriba está la capa **controller**: `MatriculaController` recibe las peticiones HTTP y `ManejadorErrores` traduce cualquier excepción a una respuesta controlada, sin mostrar stack traces."

> "Debajo, la capa **service**, con una separación importante: `MatriculaService` atiende las **consultas** y coordina el flujo, mientras que `MatriculaCommandService` concentra las **escrituras transaccionales**, que es donde vive el control de concurrencia. `VerificacionAcademicaService` es la frontera con el servicio externo simulado."

> "Luego, la capa **repository**, con `JdbcClient` y **SQL explícito**. Elegimos SQL explícito en lugar de un ORM para controlar exactamente las consultas de bloqueo, como el `SELECT FOR UPDATE`. Funciona igual sobre H2 y PostgreSQL. Las restricciones de datos están en `schema.sql` y los datos de demostración en `data.sql`."

### 3.2 Tecnologías y motivo de uso

**[Tabla de la sección 3.2]**

> "En la tabla resumimos cada tecnología y para qué la usamos. Destaco cuatro:"

> "**Java 21**, que además aporta los *virtual threads* para la llamada al servicio externo. **Spring Boot 4.1**, que compone la inyección de dependencias, MVC, transacciones y el health check con Actuator. **PostgreSQL 17 con Testcontainers**, para probar contra una base de datos real y no solo contra H2 en memoria. Y **Resilience4j**, que aporta el retry y el circuit breaker de la verificación académica."

> "Para las pruebas usamos **JUnit 5 y Spring Test**, y la interfaz se construyó con **Thymeleaf** y CSS y JavaScript propios."

## Pase a Carlos (~10 s)

> "Con esto queda claro **qué** construimos y **con qué**. Ahora Carlos explicará **cómo** lo construimos para que sea verificable: dependencias, contratos, programación defensiva, concurrencia y resiliencia."

---

## Posibles preguntas sobre mis secciones

| Pregunta | Respuesta |
|---|---|
| ¿Por qué un monolito y no microservicios? | El alcance es un solo flujo crítico; un monolito modular mantiene la transacción en una sola base de datos, lo que simplifica garantizar la atomicidad del cupo. |
| ¿Por qué separar `MatriculaService` y `MatriculaCommandService`? | Para que la verificación externa ocurra **antes** de abrir la transacción: una falla externa no retiene bloqueos ni consume cupos. |
| ¿Por qué JDBC y no JPA/Hibernate? | Para escribir el SQL de bloqueo de forma explícita y predecible, sin depender de lo que genere un ORM. |
| ¿Por qué H2 y PostgreSQL? | H2 hace la demo rápida y sin instalación; PostgreSQL 17 valida el comportamiento real de bloqueos en un motor de producción. |
| ¿Qué es "alcance real"? | Solo lo implementado y comprobado con pruebas; lo pendiente está en la sección 10 (limitaciones y trabajo futuro). |
