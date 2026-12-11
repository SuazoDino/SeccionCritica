# Agente de arqueología de SeccionCritica

API independiente de la matrícula. Analiza snapshots Git locales y devuelve afirmaciones con citas verificables. Requiere Git y Python. Para reproducir la instalación validada en Windows x64, usa Python 3.12 y el archivo de dependencias fijadas.

## Docker Compose

Desde la raíz, construye la imagen compartida e inicia FastAPI y MLflow:

```powershell
$env:ARCH_PROVIDER = 'mock'
$env:COMPOSE_PROJECT_NAME = 'seccioncritica-agent-stage6'
docker compose -f agent/compose.yaml config --quiet
docker compose -f agent/compose.yaml build
docker compose -f agent/compose.yaml up -d --no-build --pull never --wait
```

Los servicios se publican en `127.0.0.1:8000` y `127.0.0.1:5000`. Puedes cambiar los puertos con `ARCH_API_PORT` y `ARCH_MLFLOW_PORT`. Define `ARCH_REVIEW_TOKEN` antes de iniciar la API para habilitar la revisión humana. El Compose guarda los informes en su volumen y usa el servidor MLflow para los runs. La instalación nativa conserva su opción de MLflow local. Consulta el [procedimiento de Docker, CI y recuperación DVC](../docs/semana-15/docker-ci.md).

## Instalación y ejecución en PowerShell

Desde la raíz de SeccionCritica, con Python disponible en PATH:

```powershell
Set-Location agent
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-win-py312.lock.txt
$env:ARCH_PROVIDER = 'mock'
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

En otra consola:

```powershell
Invoke-RestMethod http://127.0.0.1:8000/health
$body = @{
  question = '¿Dónde aparece MatriculaCommandService?'
  revision = '42f4fbc'
} | ConvertTo-Json
Invoke-RestMethod http://127.0.0.1:8000/analyze -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
```

`/health` indica que la API responde y qué proveedor usa. `/analyze` devuelve ID de análisis, SHA, respuesta, afirmaciones citadas, inferencias, advertencias, recomendaciones, métricas y estados de validación y revisión. Cada afirmación cita IDs de la lista `evidence`. La revisión nace en `pending`. Las revisiones Git inválidas o ajenas al historial autorizado reciben HTTP 422. Un límite del grafo o error del proveedor se informa con `validation_status: incomplete` y un motivo en `termination` cuando la revisión Git ya se resolvió.

## Proveedores

- **`mock`** es el predeterminado. Busca un símbolo Java en CamelCase y, si encuentra evidencia, cita un fragmento real. Sirve para comprobar herramientas y flujo. Su salida está marcada explícitamente como simulada.
- **`openai`** utiliza una API HTTP compatible con Chat Completions. Define `ARCH_MODEL` con el identificador que admita el endpoint y `ARCH_API_URL` con la URL completa de `chat/completions`. Configura `ARCH_API_KEY` si el servidor exige autenticación. La API debe aceptar `messages` y `max_tokens` y devolver el JSON del agente en `choices[0].message.content`. Este modo envía al proveedor la pregunta y los fragmentos recuperados de las rutas autorizadas.

Para iniciar en modo real, establece las variables antes de arrancar Uvicorn:

```powershell
$env:ARCH_PROVIDER = 'openai'
$env:ARCH_API_URL = 'https://api.openai.com/v1/chat/completions'
$env:ARCH_MODEL = 'identificador-del-modelo'
# Carga ARCH_API_KEY desde tu gestor de secretos si el endpoint lo requiere.
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

También puedes copiar [`.env.example`](.env.example) a `.env` y pasar `--env-file .env` a Uvicorn. `ARCH_REPO` permite apuntar a otra copia local de SeccionCritica. `ARCH_AUTHORIZED_REF` fija la punta autorizada y por defecto es `HEAD`. Cada análisis acepta esa punta mediante `HEAD` o un SHA hexadecimal de 7 a 40 caracteres que resuelva a un commit ancestro de la punta. Un SHA explícito en `ARCH_AUTHORIZED_REF` congela el alcance entre ejecuciones.

## Arquitectura y límites

1. FastAPI resuelve la revisión y fija el presupuesto total. LangGraph alterna una decisión del modelo y una observación de herramienta. Las decisiones se validan con un esquema cerrado.
2. Las herramientas leen blobs regulares de Git. Buscan coincidencias literales en fuentes y pruebas Java, leen rangos inclusivos, consultan historial, comparan fragmentos de un archivo entre dos revisiones y recuperan contratos y dependencias desde rutas específicas. Solo se ejecutan subcomandos Git predefinidos con listas de argumentos. Se excluyen el directorio de trabajo, configuraciones locales, el dataset y archivos de secretos. Se rechazan rutas fuera de la lista permitida, enlaces simbólicos Git y blobs con patrones de credenciales reconocidos.
3. El modelo redacta hechos e inferencias con IDs de fragmentos que recibió. El validador verifica el SHA, ruta, rango y contenido, y retira las afirmaciones con citas inválidas. Cuando falta evidencia entrega un resultado explícito de insuficiencia. Una cita válida confirma la existencia del fragmento. La revisión humana determina si el fragmento sustenta la afirmación.
4. Por defecto hay hasta cinco ejecuciones de herramienta, 18 000 caracteres de observaciones, 30 s totales y 10 s por decisión del proveedor. Las lecturas tienen un máximo de 40 líneas, 4 000 caracteres por fragmento y 128 KiB por blob. El historial muestra hasta ocho revisiones y la comparación muestra fragmentos de hasta dos bloques cambiados.

La API está pensada para uso local. La búsqueda es léxica y la comparación requiere que la ruta exista en ambas revisiones. El filtro cubre formatos de credenciales reconocibles. Revisa el corpus antes de conectar un proveedor externo. Las pruebas usan un proveedor simulado o transporte HTTP en memoria. La calidad semántica queda pendiente de evaluación humana.

## MLflow, DVC y revisión

Configura `ARCH_MLFLOW_ENABLED=true` para registrar un run por análisis. `tracking_status` distingue `disabled`, `recorded` y `failed`. La respuesta lleva `run_id` únicamente si se completó el registro. La latencia mide el análisis hasta preparar la respuesta y excluye el registro en MLflow y SQLite. Los valores por defecto de MLflow y del almacenamiento de revisiones están bajo `agent/.state/`.

Con `ARCH_REVIEW_TOKEN` habilitado, recupera el informe con `GET /analyses/{analysis_id}`, consulta su decisión con `GET /analyses/{analysis_id}/review` y regístrala con `PUT` en la ruta de revisión. Estas rutas requieren `Authorization: Bearer <token>`. SQLite conserva el informe, el estado, el historial de decisiones, las notas y la fecha UTC. MLflow recibe el estado y la fecha vinculados al run. Reenviar la misma decisión permite reintentar una sincronización fallida.

Desde `agent/`, ejecuta la evaluación reproducible con el proveedor simulado:

```powershell
.\.venv\Scripts\python.exe -m app.evaluate
```

El evaluador registra cada análisis y un resumen agregado en MLflow. Informa estructura, citas y latencia. La evaluación semántica y las etiquetas del dataset siguen pendientes de revisión humana. Consulta los [comandos de MLflow, DVC y revisión](../docs/semana-15/mlops.md) y el [esquema del dataset](datasets/README.md).

## Observabilidad y drift

`GET /metrics/summary` consulta el historial de MLflow y las decisiones SQLite. Las métricas se agrupan por proveedor, modelo, prompt y SHA. Los filtros opcionales son `provider`, `model`, `prompt_sha256`, `sha` y `dataset_sha256`. Para registrar en MLflow un resumen, dos comparaciones de Data Drift y un cambio semántico sintético, ejecuta desde `agent/`:

```powershell
.\.venv\Scripts\python.exe -m app.monitor demo --provider mock
```

La [guía de observabilidad](../docs/semana-15/observabilidad-drift.md) documenta la métrica, las ventanas reales, los resultados medidos y la demostración para el curso.

## Pruebas del agente

Desde `agent/`:

```powershell
$env:ARCH_PROVIDER = 'mock'
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
```

Referencias de implementación: [Graph API de LangGraph](https://docs.langchain.com/oss/python/langgraph/graph-api) y [pruebas de FastAPI](https://fastapi.tiangolo.com/tutorial/testing/).
