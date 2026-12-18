# Profiling y rendimiento · Examen final

Medición realizada el 2026-12-18 sobre la **imagen Docker de producción** (`Prototipo/Dockerfile`, perfil `prod`)
con PostgreSQL 17. Se siguió el ciclo completo: *baseline* → profiling → cuello de botella → optimización →
nueva medición.

## 1. Entorno y método

| Elemento | Valor |
|---|---|
| App | Imagen de producción, `--cpus=1 -m 512m` (la misma memoria que el plan gratuito de Render) |
| Base | `postgres:17`, `--cpus=1`, plan real de Ingeniería de Software (88 cursos, oferta de 8.º ciclo) |
| Datos de carga | 200 alumnos de 8.º ciclo ([`sembrar.sql`](../../Prototipo/rendimiento/sembrar.sql)) |
| Generador | [`carga.py`](../../Prototipo/rendimiento/carga.py): Python, solo biblioteca estándar, una sesión real por usuario (login con CSRF, cookie de sesión) |
| Concurrencia | 50 usuarios simultáneos, que arrancan a la vez gracias a una barrera |
| Profiler | Java Flight Recorder (`-XX:StartFlightRecording`, `settings=profile`) + [`perfil.py`](../../Prototipo/rendimiento/perfil.py) |

**Escenarios:**

- `login`: 50 alumnos inician sesión a la vez (BCrypt).
- `oferta`: cada alumno pide `GET /oferta` 20 veces, 1000 peticiones en total. Es la página más pesada y la
  más visitada durante la matrícula.
- `matricula`: los 50 alumnos piden la **misma** sección a la vez, que es la contención máxima sobre
  `SELECT … FOR UPDATE`.

Cada configuración se ejecutó dos veces en el mismo contenedor y se reporta la **segunda corrida**, con la JVM
ya caliente. Las configuraciones A y C se repitieron en contenedores nuevos para descartar ruido.

```bash
# Reproducir (desde Prototipo/, con la app en :18080 y la base sembrada)
docker exec -i <db> psql -U seccion -d seccioncritica < rendimiento/sembrar.sql
python3 rendimiento/carga.py --url http://localhost:18080 --usuarios 50 --repeticiones 20 --seccion <id>
```

## 2. Baseline (configuración original)

JVM: `-XX:+UseSerialGC -XX:TieredStopAtLevel=1` (solo el compilador JIT C1), SpEL interpretado.

| Escenario | p50 | p95 | p99 | Throughput |
|---|---:|---:|---:|---:|
| login | 4 784 ms | 5 480 ms | 5 503 ms | 8,9 req/s |
| **oferta** | **1 303 ms** | **2 391 ms** | **3 088 ms** | **34,7 req/s** |
| matricula | 39 ms | 55 ms | 60 ms | — |

Repetición en un contenedor nuevo: oferta p50 1 300 ms, p95 2 193 ms, 35,5 req/s.

**Consistencia bajo contención:** en todas las corridas, cada sección terminó con exactamente
`cupo_maximo` matrículas y `cupo_disponible = 0`. Hubo 15 secciones disputadas por 50 alumnos cada una y en
ninguna hubo sobreventa.

## 3. Profiling: dónde está el cuello de botella

Se analizaron con JFR las muestras de CPU de los hilos que atendían peticiones (`DispatcherServlet.doDispatch`):

| Fase de la petición | % de las muestras de CPU |
|---|---:|
| **Render de la plantilla Thymeleaf** (`DispatcherServlet.render`) | **91 %** |
| Controlador + servicio + consultas SQL | 9 % |

Dentro del render:

- El 41 % de las muestras evaluaba expresiones **SpEL** (`SPELVariableExpressionEvaluator`,
  `PropertyOrFieldReference`, `AccessorUtils`), resueltas por reflexión en cada evaluación.
- No hubo muestras del parser (`AttoParser`): la caché de plantillas funciona, así que el costo no es volver a
  leer el HTML.
- La página de oferta pesa unos 84 KB, con 19 secciones y varias expresiones por fila.

**Hallazgo:** el cuello de botella **no es la base de datos sino el CPU del render**. Además, la JVM estaba
limitada al compilador C1 (`TieredStopAtLevel=1`). Esa opción ahorra memoria al arrancar, pero C1 no optimiza
bien el código con mucha reflexión, como SpEL.

`login` es lento **a propósito**: BCrypt con costo 10 es intencionalmente costoso para frenar ataques de
fuerza bruta. No se optimiza.

## 4. Optimización (una variable a la vez)

| Config. | Cambio | oferta p50 | oferta p95 | Throughput | Memoria bajo carga |
|---|---|---:|---:|---:|---:|
| A | Baseline (solo C1) | 1 303 ms | 2 391 ms | 34,7 req/s | 215 MB |
| B | + JIT completo (C1 + C2) | 708 ms | 1 702 ms | 58,5 req/s | 289 MB |
| **C** | **B + SpEL compilado a bytecode** | **593 ms** | **954 ms** | **83,4 req/s** | **288 MB** |
| C (repetición) | | 595 ms | 993 ms | 80,8 req/s | 289 MB |

Cambios aplicados:

1. [`Dockerfile`](../../Prototipo/Dockerfile): se quita `-XX:TieredStopAtLevel=1`.
2. [`application.properties`](../../Prototipo/src/main/resources/application.properties):
   `spring.thymeleaf.enable-spring-el-compiler=true`.

Costo: unos 75 MB más de memoria, por el código compilado por C2. El total queda en unos 300 MB de 512 MB.

## 5. Nueva medición (imagen final, sin profiler)

| Escenario | p50 | p95 | p99 | Throughput |
|---|---:|---:|---:|---:|
| **oferta** (2.ª corrida) | **515 ms** | **990 ms** | 1 286 ms | **82,7 req/s** |
| **oferta** (3.ª corrida) | **410 ms** | **713 ms** | 897 ms | **105,5 req/s** |
| login | 3 700 ms | 4 687 ms | 4 791 ms | 10,4 req/s |
| matricula | 114 ms | 202 ms | 205 ms | — |

Memoria estable en unos 300 MB tras tres corridas.

**Resultado en `/oferta`:** el throughput pasó de **×2,4 a ×3** (35 → 83–105 req/s) y el **p95 bajó entre
59 % y 70 %** (2,39 s → 0,99–0,71 s). Con la grabación JFR posterior, la parte de SpEL dentro del render bajó
del 41 % al 31 %.

**Nota sobre `matricula`:** con C2 la ráfaga tarda más en las primeras corridas (40 → ~110–180 ms de p50).
Al repetir la ráfaga sobre la misma JVM baja otra vez (164 → 152 → 57 ms). Es **calentamiento del JIT**:
con 1 CPU, los hilos de compilación de C2 compiten con las peticiones mientras optimizan una ruta que hasta
ese momento se había ejecutado pocas veces. No es una regresión.

## 6. Límites y siguiente paso

- El plan gratuito de Render da una fracción de CPU, menos que el `--cpus=1` usado aquí. Los valores
  absolutos allá serán menores, pero la mejora relativa se mantiene porque el cuello de botella es CPU.
- El render sigue siendo el principal consumidor de CPU (87 %). El siguiente paso sería reducir el HTML de la
  oferta: cargar el detalle de cada curso al expandirlo o cachear fragmentos. Hoy no hace falta: 50 alumnos
  simultáneos ya se atienden con p95 por debajo de 1 s.
- En producción, la latencia por URL se observa en `/actuator/metrics/http.server.requests`, accesible solo
  para el administrador (ver [observabilidad](../examen-final.md#5-observabilidad-10-)).
