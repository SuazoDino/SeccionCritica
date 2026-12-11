# Docker y CI del agente · Semana 15

El Compose ejecuta dos servicios con una imagen compartida para Linux y Python 3.12. La etiqueta base está fijada por digest y las dependencias Python se instalan desde un lock resuelto para Linux x86_64. Git se instala desde los repositorios Debian de la imagen base. El lock de pruebas fija Pytest y se instala en el runner, fuera de la imagen de ejecución.

| Servicio | Responsabilidad | Estado persistente | Puerto local |
|---|---|---|---|
| `api` | FastAPI y LangGraph, consultas Git, informes y revisión humana. Publica las ejecuciones y consulta métricas vía `http://mlflow:5000`. | `agent_reviews` contiene `reviews.sqlite3`. | `8000` |
| `mlflow` | API y UI de seguimiento, métricas, runs y servicio de artefactos. | `mlflow_data` contiene su SQLite y el directorio de artefactos. | `5000` |

Los dos servicios usan UID/GID 10001, sistema de archivos raíz de solo lectura y `/tmp` temporal. Solo la API monta `.git` en `/repo/.git` en modo de lectura. Ese montaje contiene las referencias y objetos necesarios para las herramientas sobre SHA. El árbol de trabajo, las credenciales de entorno, los entornos virtuales y los estados locales quedan fuera de la imagen. Cada servicio tiene su propio SQLite y un solo worker. El adaptador local de MLflow sigue disponible mediante `ARCH_MLFLOW_DIR`; el Compose selecciona el servidor mediante `ARCH_MLFLOW_TRACKING_URI`. Los artefactos se transfieren por el servidor y la API no abre la base SQLite de MLflow. El Compose proporciona la misma URI a `ARCH_MLFLOW_TRACKING_URI` y `MLFLOW_TRACKING_URI`, que MLflow 3.5.1 consulta al resolver el proxy de artefactos. La validación de `Host` admite `mlflow:5000` y los accesos locales, incluido el puerto. [Docker Compose](https://docs.docker.com/reference/compose-file/services/) · [Servidor de tracking MLflow](https://mlflow.org/docs/latest/tracking/server/)

El Compose funciona con Spring Boot y PostgreSQL apagados. El socket Docker queda en el host. Los dos puertos se enlazan a `127.0.0.1`. El laboratorio usa almacenamiento local y carece de autenticación multiusuario para MLflow.

## Demostración en PowerShell

Desde la raíz del repositorio con Docker Desktop en modo Linux y Python 3.12 en `agent/.venv`. Si los puertos están ocupados, define `ARCH_API_PORT` o `ARCH_MLFLOW_PORT` antes de configurar los servicios. Para un clon normal, deja el montaje Git predeterminado. Si el historial está en otra ubicación, indica el directorio Git real con `ARCH_GIT_DIR`.

```powershell
Set-Location agent
$env:COMPOSE_PROJECT_NAME = 'seccioncritica-agent-stage6'
$env:ARCH_PROVIDER = 'mock'
$env:ARCH_API_KEY = ''
$env:ARCH_REVIEW_TOKEN = [Net.NetworkCredential]::new('', (Read-Host 'Token local de revisión' -AsSecureString)).Password
$smoke = Join-Path $env:TEMP "seccioncritica-agent-smoke-$([guid]::NewGuid()).json"
docker compose config --quiet
docker compose build
docker compose up -d --no-build --pull never --wait --wait-timeout 150
docker compose ps

.\.venv\Scripts\python.exe scripts/smoke.py create --state $smoke
docker compose restart
.\.venv\Scripts\python.exe scripts/smoke.py verify --state $smoke
```

El script comprueba `/health`, ejecuta `/analyze` contra `42f4fbc` y valida la cita recuperada. Envía una revisión de prueba `changes_requested` sobre ese informe y consulta `/metrics/summary`. También consulta el run y el listado de artefactos directamente en la API MLflow. Después del reinicio verifica el mismo informe, revisión, métricas y run. Guarda el identificador del run y la respuesta de revisión en el archivo temporal, sin el token.

Ante el profesor, abre `http://127.0.0.1:5000` o el puerto que configuraste. En el experimento `seccioncritica-arqueologia`, busca el `run_id` que imprimió el script y muestra `analysis.json`, los parámetros del análisis, las métricas y la etiqueta de revisión. Muestra el resumen de la API en otra consola con los puertos predeterminados:

```powershell
Invoke-RestMethod http://127.0.0.1:8000/health
Invoke-RestMethod 'http://127.0.0.1:8000/metrics/summary?provider=mock' | ConvertTo-Json -Depth 8
```

Usa `docker compose stop` para detener los servicios o `docker compose down` para retirar sus contenedores y red conservando los volúmenes. El histórico de la instalación nativa en `agent/.state` tiene sus propios archivos y no se importa automáticamente al Compose.

## Dataset oficial y CI

El puntero DVC gestiona `agent/datasets/evaluation.jsonl`. Los 12 casos y sus estados pendientes se conservan. En otro equipo, copia el almacén local autorizado `agent/.state/dvc-remote` a la misma ruta del clon, o apunta una configuración DVC local a una copia completa. Desde la raíz:

```powershell
$env:DVC_NO_ANALYTICS = 'true'
$env:DVC_SITE_CACHE_DIR = Join-Path (Get-Location) 'agent/.state/dvc-site-cache'
.\agent\.venv\Scripts\dvc.exe pull agent/datasets/evaluation.jsonl.dvc
Get-FileHash agent/datasets/evaluation.jsonl -Algorithm SHA256
```

El SHA-256 esperado es `97d1bbefd1a3e21d2ebe3f93bae854ec2816ec35e695dfe08fec41104e182696`. El puntero Git requiere que los objetos estén en caché o en el almacén. Para recuperar los datos en CI haría falta suministrar al runner una copia autorizada del almacén, ejecutar `dvc pull agent/datasets/evaluation.jsonl.dvc` y verificar el hash antes de las pruebas que lo requieren. El runner hospedado actual carece de esa copia y el workflow usa [una fixture versionada de dos casos](../../agent/tests/fixtures/evaluation.jsonl). Pytest valida su estructura y lee sus citas en Git. La prueba de conservación del dataset oficial se omite explícitamente cuando falta el archivo. [Guía DVC del proyecto](mlops.md#versionar-comprobar-y-recuperar-el-dataset)

## Separación de workflows

| Workflow | Alcance |
|---|---|
| [CI Java](../../.github/workflows/ci.yml) | Maven, pruebas de Java con PostgreSQL y puertas de calidad y seguridad de semana 14. Conserva la comparación de cobertura contra la base. |
| [CI del agente](../../.github/workflows/agent-ci.yml) | Pull requests y pushes a `main` que afectan al agente o su configuración DVC, y ejecución manual. Hace checkout completo sin persistir credenciales, instala los locks Linux, ejecuta Pytest, construye la imagen y valida FastAPI, Git de solo lectura, MLflow y persistencia. Siempre retira los recursos temporales de su proyecto Compose único. |

El workflow usa el proveedor mock y un token sintético de revisión. El mock recupera evidencias Git y permite comprobar el flujo. La calidad semántica y la ejecución con proveedor real quedan pendientes de evaluación. El YAML está implementado y sus verificaciones principales se reprodujeron en local. La ejecución en GitHub Actions y la configuración de protección de rama quedan sin verificar.

## Evidencia local

| Comprobación | Resultado observado |
|---|---|
| Pytest local en Windows | 31 aprobadas, incluidas las 30 previas y la validación de la fixture. |
| Pytest en un contenedor Linux sin el dataset oficial | 30 aprobadas y 1 omitida, la prueba de conservación del archivo oficial. La evaluación corrió con la fixture. |
| Compose e imagen | Configuración válida, una construcción inicial, `pip check` correcto y ambos servicios `healthy` en el proyecto `seccioncritica-agent-stage6`. |
| FastAPI y Git | `/health` devolvió `mock`; `/analyze` devolvió una cita verificable de `MatriculaCommandService.java:27` en `42f4fbc`. Se comprobó UID 10001, `/repo/.git` de solo lectura y ausencia de socket Docker. |
| MLflow y persistencia | Run `16642d8c3fd244169137a0a6f7f85209`, análisis `a8478c14-ec0a-47ae-88f6-4142aad4b3d6`, latencia de análisis 1634,73 ms y muestra de un análisis en `/metrics/summary`. Tras reiniciar ambos servicios se recuperaron el mismo informe, revisión `changes_requested`, métrica y artefacto `analysis.json`. |
| Dataset | El SHA-256 del archivo oficial local coincide con el valor de la etapa 3. |
