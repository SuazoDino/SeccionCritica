# Piloto con un proveedor LLM real

El adaptador usa un endpoint compatible con Chat Completions y espera una acción JSON en `choices[0].message.content`. El piloto queda **preparado y sin ejecutar contra un proveedor real**. Hace falta seleccionar el endpoint y el modelo, aportar una credencial propia si el servidor la exige y autorizar el envío de preguntas y fragmentos Git.

| Variable | Uso y valor predeterminado |
|---|---|
| `ARCH_PROVIDER` | `mock` por defecto. `openai` activa el adaptador compatible. El evaluador usa `--provider` para la ejecución. |
| `ARCH_API_URL` | URL completa de Chat Completions. Por defecto `https://api.openai.com/v1/chat/completions`. |
| `ARCH_MODEL` | Identificador del modelo en el endpoint. Obligatorio en modo `openai`. |
| `ARCH_API_KEY` | Credencial de ejecución. Si se proporciona, se envía como encabezado Bearer al endpoint. |
| `ARCH_ALLOW_EXTERNAL_LLM` | `false` por defecto. La API exige `true` para activar el envío. El evaluador exige `--allow-code-egress` en la invocación. |
| `ARCH_TIMEOUT_SECONDS` | Presupuesto del análisis antes de registrar y persistir. Por defecto 30 s. |
| `ARCH_PROVIDER_TIMEOUT_SECONDS` | Límite por llamada al adaptador. Por defecto 10 s. |
| `ARCH_MAX_ITERATIONS` | Máximo de iteraciones de herramientas. Por defecto 5. |
| `ARCH_MAX_CONTEXT_CHARS` | Máximo de caracteres de observaciones acumuladas. Por defecto 18 000. |
| `ARCH_PROVIDER_MAX_OUTPUT_TOKENS` | Límite solicitado por llamada con `max_tokens`. Por defecto 1500. |

El límite de contexto se aplica en caracteres. El proveedor contabiliza sus tokens y costes. El grafo puede reenviar el contexto acumulado en varias decisiones. La autorización debe cubrir la pregunta y las observaciones recuperadas por las herramientas del corpus Git permitido. Los rangos de la ficha de revisión sustentan la evaluación. Las herramientas seleccionan sus propios fragmentos dentro de las rutas y revisiones autorizadas. [Alcance Git implementado](../../agent/app/git_tools.py)

## Tres casos del piloto

| ID | Tema | Qué debe comprobar una persona |
|---|---|---|
| `sc-01` | Arquitectura | Separación entre consulta, verificación académica y comando transaccional. |
| `sc-05` | Concurrencia | Orden y alcance de los bloqueos en los flujos indicados. |
| `sc-07` | Evolución histórica | Cambio comprobable de `1b4be6a` y su efecto sobre la prioridad de la fila. |

El evaluador real admite de uno a tres IDs explícitos y comprueba selección y consentimiento antes de analizar. Envía pregunta, SHA y categoría al agente. Las respuestas de referencia quedan disponibles para el revisor.

## Ejecución local en PowerShell

Desde la raíz, después de autorizar el endpoint y el envío:

~~~powershell
Set-Location agent
$env:ARCH_API_URL = Read-Host 'URL HTTPS completa de Chat Completions autorizada'
$env:ARCH_MODEL = Read-Host 'Identificador exacto del modelo'
$env:ARCH_API_KEY = [Net.NetworkCredential]::new('', (Read-Host 'Clave del proveedor, si la exige' -AsSecureString)).Password
$env:ARCH_PROVIDER = 'mock'
$env:ARCH_MAX_ITERATIONS = '4'
$env:ARCH_MAX_CONTEXT_CHARS = '10000'
$env:ARCH_TIMEOUT_SECONDS = '45'
$env:ARCH_PROVIDER_TIMEOUT_SECONDS = '12'
$env:ARCH_PROVIDER_MAX_OUTPUT_TOKENS = '800'
try {
    .\.venv\Scripts\python.exe -m app.evaluate --provider openai --case sc-01 --case sc-05 --case sc-07 --allow-code-egress
    if ($LASTEXITCODE) { throw 'El piloto terminó con análisis incompletos o un registro fallido.' }
} finally {
    Remove-Item Env:ARCH_API_KEY -ErrorAction SilentlyContinue
}
~~~

`--provider openai` selecciona el adaptador del piloto. La API publicada puede seguir en modo `mock`. Por defecto, el piloto nativo usa el MLflow local de `agent/.state`. Si quieres usar el servidor Compose para los runs, configura estas dos variables antes de la invocación. El texto del informe y su revisión se recuperan desde el SQLite de la instancia que ejecutó el análisis.

~~~powershell
$env:ARCH_MLFLOW_TRACKING_URI = 'http://127.0.0.1:5000'
$env:MLFLOW_TRACKING_URI = $env:ARCH_MLFLOW_TRACKING_URI
~~~

## Ejecución en Docker

La imagen comprobada en la etapa 6 carece de la selección y el control de envío incorporados aquí. Para usar el contenedor en el piloto, construye una vez con el código actual y reutiliza los volúmenes. Desde la raíz:

~~~powershell
Set-Location agent
$env:COMPOSE_PROJECT_NAME = 'seccioncritica-agent-stage6'
$env:ARCH_PROVIDER = 'mock'
$env:ARCH_ALLOW_EXTERNAL_LLM = 'false'
Remove-Item Env:ARCH_API_KEY -ErrorAction SilentlyContinue
docker compose build api
docker compose up -d --no-build --pull never --wait
~~~

Repite solo las asignaciones de entorno del bloque local para configurar URL, modelo, clave y presupuestos. Tras autorizar el envío, lanza este evaluador efímero. El montaje del dataset es de solo lectura y la API publicada sigue en `mock`.

~~~powershell
$dataset = (Resolve-Path .\datasets\evaluation.jsonl).Path
try {
    docker compose run --rm --no-deps -T --volume "${dataset}:/evaluation/evaluation.jsonl:ro" api python -m app.evaluate --dataset /evaluation/evaluation.jsonl --provider openai --case sc-01 --case sc-05 --case sc-07 --allow-code-egress
    if ($LASTEXITCODE) { throw 'El piloto terminó con análisis incompletos o un registro fallido.' }
} finally {
    Remove-Item Env:ARCH_API_KEY -ErrorAction SilentlyContinue
}
~~~

Para una demostración interactiva autorizada en la API, cambia `ARCH_PROVIDER` a `openai` y `ARCH_ALLOW_EXTERNAL_LLM` a `true`, configura la misma URL, modelo, clave y límites, y aplica `docker compose up -d --no-build --pull never --wait api`. Al terminar, borra la clave de la sesión y vuelve a `mock` y `false` con el mismo comando. Evita imprimir la configuración expandida de Compose o inspeccionar el entorno del contenedor mientras tenga la clave.

## Evidencia y revisión

Cada run de análisis registra proveedor, modelo, SHA, latencia, iteraciones, citas válidas e inválidas y estado de salida, incluida la evidencia insuficiente. Los conteos `provider_calls` y `usage_reported_calls` muestran cuántas decisiones del adaptador se registraron y cuántas informaron al menos un contador de tokens. Los campos que el servidor omite quedan ausentes. Los totales representan solo los valores reportados. El run agregado registra el hash del dataset, los IDs elegidos y los IDs de los análisis. La clave se lee en tiempo de ejecución y queda fuera de los artefactos y el JSON de evaluación.

La validación de citas comprueba su existencia en Git. La corrección semántica exige revisar el contenido, cobertura de la pregunta, apoyo de cada afirmación e inferencias. Las referencias y los informes tienen revisiones separadas. La [ficha del dataset](revision-dataset.md) orienta la aprobación de referencias; la [guía de demostración](demo.md) muestra cómo consultar y registrar la revisión de un informe.
