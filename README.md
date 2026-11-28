# Sección Crítica

Motor de matrícula de código abierto con control de cupos concurrentes.

## Carátula

- **Universidad:** Universidad Nacional de Ingeniería (UNI) — FIIS
- **Curso:** Construcción de Software II – SW707
- **Docente:** Anibal Guillen
- **Semestre:** 2026-II
- **Integrantes:**

| Nombre completo | Código |
|---|---|
| **Suazo Zanabria Dino** | *20231324K* |
| **Chavez Oliva Carlos** | *20230131G* |

## Descripción

Durante la apertura de matrícula, miles de estudiantes compiten por cupos limitados. Sin control de concurrencia se generan sobrecupos, cruces de horario y caídas del sistema. **Sección Crítica** resuelve ese núcleo (cupos, concurrencia, reglas académicas, resiliencia) de forma configurable para distintas instituciones.

Documentación: [`docs/informes/informe-final-v1.0.md`](docs/informes/informe-final-v1.0.md) · [`docs/exposicion/demostracion-v1.0.md`](docs/exposicion/demostracion-v1.0.md) · [`docs/evidencias/evidencias-v1.0.md`](docs/evidencias/evidencias-v1.0.md) · [`Prototipo/README.md`](Prototipo/README.md) · [índice de `docs/`](docs/README.md)

## Stack del prototipo

Java 21 · Spring Boot 4.1 (Web MVC, Security, JDBC, Actuator) · Thymeleaf · H2 (demo) / PostgreSQL 17 · Docker Compose · JUnit 5 + Testcontainers

Previstos para versiones siguientes: API REST/OpenAPI, autenticación, reglas intercambiables por institución y migraciones versionadas. Resilience4j ya se usa en v1.0 para la frontera de verificación académica.

## Ejecutar

Requisitos: JDK 21. Maven no es necesario: se usa el wrapper incluido (`mvnw`).

```powershell
Set-Location Prototipo
.\mvnw.cmd spring-boot:run
```

Abre http://localhost:8080 e inicia sesión con una cuenta de prueba:

| Usuario | Quién | Contraseña |
|---|---|---|
| `20230001A`, `20230002B`, `20230003C` | Estudiantes Ana, Luis y María | `Matricula2026` |
| `admin` | Panel de administración | `Matricula2026` |
| `20230006F` | Carla, cuenta sin activar (prueba "Activa tu cuenta") | — |

Esa contraseña solo existe en el modo demo; la pantalla de acceso no la muestra. Fuera del modo demo, cada estudiante activa su cuenta con un enlace a su correo.

Funciones: matrícula con control de cupos concurrente, lista de espera con asignación automática, historial de movimientos, constancia de matrícula en PDF, "Mi cuenta" y un panel de administración (ocupación de cupos, cursos, secciones y alumnos). El detalle está en [`Prototipo/README.md`](Prototipo/README.md#funciones-del-portal).

La demo usa H2 en memoria; no requiere base de datos instalada.

Con PostgreSQL (requiere Docker):

```powershell
Set-Location Prototipo
Copy-Item .env.example .env
$env:DB_PASSWORD='elige-una-clave-local'
docker compose up -d db
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=postgres"
```

Estado de la aplicación: http://localhost:8080/actuator/health

## Pruebas

```powershell
Set-Location Prototipo
.\mvnw.cmd clean verify
```

La evidencia v1.0 comprobada incluye PostgreSQL 17 mediante Testcontainers; Docker debe estar operativo para reproducir esa parte.

`verify` además ejecuta las pruebas de arquitectura (ArchUnit) y exige al menos 85 % de cobertura de líneas y 75 % de ramas (JaCoCo). Las pruebas de mutación se ejecutan bajo demanda con `mvnw test-compile org.pitest:pitest-maven:mutationCoverage`. El reporte queda en `Prototipo/target/site/jacoco/index.html`.

### Integración continua

[`.github/workflows/ci.yml`](.github/workflows/ci.yml) corre `mvnw verify` en GitHub Actions con cada push a `main` y en cada pull request. Si falla una prueba, una regla de arquitectura o el umbral de cobertura, el check queda en rojo. El reporte de JaCoCo se publica como artefacto de la ejecución.

## Estructura

El repositorio separa el **código** (monolito web modular en capas, dentro de `Prototipo/`) de la **documentación** (`docs/`).

```
.
├── README.md · LICENSE · .gitignore
├── .github/workflows/ci.yml           integración continua: pruebas, arquitectura y cobertura
├── docs/                              documentación del proyecto (índice en docs/README.md)
│   ├── informes/                      informe final v1.0, documento técnico parcial y resumen de entrega
│   ├── tecnica/                       contratos y concurrencia, análisis de dependencias
│   ├── exposicion/                    guía de demostración y guiones de exposición
│   └── evidencias/                    índice de evidencias, resultado de pruebas y capturas
│       ├── capturas-v1.0/             capturas numeradas de la entrega v1.0
│       └── capturas-prototipo/        capturas del prototipo inicial
└── Prototipo/                         proyecto Spring Boot (Maven)
    ├── README.md                      guía de ejecución, demo, pruebas y decisiones
    ├── pom.xml · mvnw · mvnw.cmd · compose.yaml · .env.example
    └── src/
        ├── main/java/pe/uni/seccioncritica/
        │   ├── Application.java
        │   ├── controller/            capa web: páginas, formularios y manejo global de errores
        │   ├── seguridad/             Spring Security: login, bloqueo por intentos, sesión y usuario autenticado
        │   ├── service/               reglas de matrícula, transacciones y verificación académica
        │   ├── repository/            acceso a datos con SQL explícito (JdbcClient)
        │   ├── model/                 records de dominio y de vista
        │   └── exception/             excepciones de dominio
        ├── main/resources/            perfiles, schema.sql, data.sql, templates/, static/
        └── test/java/pe/uni/seccioncritica/   pruebas espejo por capa (controller, service, model) y arquitectura/
```

Flujo de dependencias entre capas: `controller → service → repository → model`, con `exception` y `model` como paquetes compartidos. `ArquitecturaTest` comprueba esta dirección en cada build.

## Documentación técnica

Índice completo en [`docs/README.md`](docs/README.md).

- [`docs/informes/semana13-verificacion.md`](docs/informes/semana13-verificacion.md): Semana 13 aplicada (pirámide de pruebas, dobles, TDD, cobertura de ramas y pruebas de mutación).
- [`docs/informes/semana12-refactorizacion-y-calidad.md`](docs/informes/semana12-refactorizacion-y-calidad.md): v1.1 con los temas de la Semana 12 aplicados (pruebas, arquitectura, McCabe, refactorizaciones, deuda técnica, Strangler Fig).
- [`docs/informes/informe-final-v1.0.md`](docs/informes/informe-final-v1.0.md): informe académico consolidado y matriz de rúbrica.
- [`docs/informes/documentacion-tecnica-parcial.md`](docs/informes/documentacion-tecnica-parcial.md): documento técnico del parcial.
- [`docs/exposicion/demostracion-v1.0.md`](docs/exposicion/demostracion-v1.0.md): pasos de exposición y comandos PowerShell.
- [`docs/evidencias/evidencias-v1.0.md`](docs/evidencias/evidencias-v1.0.md): capturas de la demostración y de las pruebas.
- [`docs/evidencias/evidencia-pruebas-v1.0.md`](docs/evidencias/evidencia-pruebas-v1.0.md): resultado comprobado de pruebas.
- [`docs/tecnica/analisis-dependencias.md`](docs/tecnica/analisis-dependencias.md): árbol Maven y auditoría OWASP.
- [`docs/tecnica/contratos-matricula-y-concurrencia.md`](docs/tecnica/contratos-matricula-y-concurrencia.md): contratos y concurrencia.

## Licencia

Apache 2.0. Ver [`LICENSE`](LICENSE).
