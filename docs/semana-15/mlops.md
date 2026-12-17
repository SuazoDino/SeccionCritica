# MLOps y revisión humana · Semana 15

La API y el evaluador funcionan con Git y almacenamiento local. Java y el sistema de matrícula pueden permanecer apagados. La instalación validada usa Python 3.12, MLflow 3.18.2 y DVC 3.67.1 (Linux x64 y Docker; el lock de Windows x64 se resolvió con uv para esa plataforma).

## Iniciar la API

Desde la raíz del repositorio:

```powershell
Set-Location agent
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements-win-py312.lock.txt
$env:ARCH_PROVIDER = 'mock'
$env:ARCH_MLFLOW_ENABLED = 'true'
$env:ARCH_REVIEW_TOKEN = [Net.NetworkCredential]::new('', (Read-Host 'Token local de revisión' -AsSecureString)).Password
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```

Si el entorno del agente ya está instalado, empieza por las variables de entorno. `ARCH_MLFLOW_DIR` permite cambiar la ubicación de la base `tracking.sqlite3` y los artefactos. `ARCH_MLFLOW_EXPERIMENT` cambia el nombre del experimento. `ARCH_REVIEW_DB` cambia el archivo SQLite de revisión. Los valores predeterminados se resuelven respecto de `agent/.state`. Usa un token propio y conserva la API en localhost.

## Analizar y revisar un informe

Desde otra consola local:

```powershell
$base = 'http://127.0.0.1:8000'
$body = @{ question='¿Dónde aparece MatriculaCommandService?'; revision='42f4fbc' } | ConvertTo-Json
$report = Invoke-RestMethod "$base/analyze" -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
$report | Select-Object analysis_id, run_id, tracking_status, validation_status, review_status, latency_ms
$token = [Net.NetworkCredential]::new('', (Read-Host 'Mismo token local de revisión' -AsSecureString)).Password
$headers = @{ Authorization = "Bearer $token" }
$url = "$base/analyses/$($report.analysis_id)/review"
Invoke-RestMethod "$base/analyses/$($report.analysis_id)" -Headers $headers
Invoke-RestMethod $url -Headers $headers
$decision = @{ status='approved'; notes='Se comprobaron las citas del informe.' } | ConvertTo-Json
Invoke-RestMethod $url -Method Put -Headers $headers -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($decision))
```

Usa `status='rejected'` para rechazar, `status='changes_requested'` para pedir correcciones o `status='pending'` para devolverlo a revisión. El texto del informe, las notas y el historial viven en SQLite local y se consultan por las rutas protegidas. MLflow recibe el estado y la fecha de la última decisión. Si `mlflow_sync` es `failed`, el cambio ya quedó en SQLite. Reenvía la misma decisión para reintentar el espejo sin crear otro evento idéntico. Si el análisis se ejecutó con tracking desactivado o fallido, la revisión queda como `not_linked`.

Para ver un run, inicia la interfaz después de registrar el primer análisis. Desde la raíz del repositorio en otra consola:

```powershell
Set-Location agent
$mlflowRoot = (Resolve-Path .state/mlflow).Path.Replace('\','/')
.\.venv\Scripts\mlflow.exe ui --backend-store-uri "sqlite:///$mlflowRoot/tracking.sqlite3" --host 127.0.0.1 --port 5000
```

Abre `http://127.0.0.1:5000`, elige el experimento `seccioncritica-arqueologia` y localiza el `run_id`. El artefacto `analysis.json` contiene la proyección estructural del informe: metadatos, métricas, coordenadas de evidencia y asociaciones de citas. Se excluyen la pregunta, el texto del modelo, el código recuperado, las notas y los detalles de excepciones. El registro distingue la terminación del análisis y el éxito de tracking. Un fallo parcial puede dejar un run marcado `FAILED`. El cálculo de latencia excluye la escritura posterior en MLflow y SQLite. [API de seguimiento de MLflow](https://mlflow.org/docs/latest/api_reference/python_api/mlflow.client.html)

## Versionar, comprobar y recuperar el dataset

DVC gestiona `agent/datasets/evaluation.jsonl` desde su [puntero](../../agent/datasets/evaluation.jsonl.dvc). Git registra el puntero y la configuración DVC. El almacenamiento `local` reside en `agent/.state/dvc-remote` y se ignora en Git. Los 12 casos y su estado `pending` se conservan byte por byte.

Desde la raíz:

```powershell
$env:DVC_NO_ANALYTICS = 'true'
$env:DVC_SITE_CACHE_DIR = Join-Path (Get-Location) 'agent/.state/dvc-site-cache'
.\agent\.venv\Scripts\dvc.exe status agent/datasets/evaluation.jsonl.dvc
Get-FileHash agent/datasets/evaluation.jsonl -Algorithm SHA256
```

SHA-256 esperado: `97d1bbefd1a3e21d2ebe3f93bae854ec2816ec35e695dfe08fec41104e182696`.

En otra instalación con los metadatos Git, copia el directorio completo `agent/.state/dvc-remote` desde esta instalación a la misma ruta en la copia nueva. Luego ejecuta desde su raíz:

```powershell
.\agent\.venv\Scripts\dvc.exe pull agent/datasets/evaluation.jsonl.dvc
Get-FileHash agent/datasets/evaluation.jsonl -Algorithm SHA256
```

Si el almacén está en otra ubicación, configúrala solo en esa instalación con `dvc remote modify --local local url <ruta-absoluta>` antes del pull. El remote local no se transporta con Git. Si se pierde el almacén y la caché, el puntero por sí solo no reconstruye el archivo. Para este dataset inicial, el commit `094f1dd` conserva el JSONL como respaldo histórico, con posible conversión de finales de línea según la extracción. Verifica los bytes con el SHA-256. [DVC pull](https://doc.dvc.org/command-reference/pull)

Para restaurar sin tocar el archivo original, usa una carpeta independiente con una caché vacía:

```powershell
$dvc = (Resolve-Path .\agent\.venv\Scripts\dvc.exe).Path
$store = (Resolve-Path .\agent\.state\dvc-remote).Path
$restore = New-Item -ItemType Directory (Join-Path (Resolve-Path .\agent\.state).Path "restore-$([guid]::NewGuid())")
Copy-Item agent/datasets/evaluation.jsonl.dvc $restore.FullName
$originalHash = (Get-FileHash agent/datasets/evaluation.jsonl).Hash
Push-Location $restore.FullName
try {
  & $dvc init --no-scm
  & $dvc remote add -d local $store
  & $dvc pull evaluation.jsonl.dvc
  if ((Get-FileHash evaluation.jsonl).Hash -ne $originalHash) { throw 'SHA-256 distinto' }
} finally {
  Pop-Location
}
```

## Evaluar el agente

Desde la raíz:

```powershell
Set-Location agent
.\.venv\Scripts\python.exe -m app.evaluate --provider mock
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
```

El evaluador valida la estructura JSONL y la respuesta de cada llamada, envía al agente pregunta, SHA y categoría, y registra un run por análisis y otro agregado. Cada run identifica el dataset con su SHA-256. El resumen informa respuestas estructuradas, estados de citas, errores y latencia mediana. Un ID válido confirma que el fragmento existe en el SHA. Las respuestas de referencia pendientes quedan fuera de métricas como accuracy y F1. La aprobación de un informe y la revisión de referencias del dataset se registran por separado.

El proveedor mock cita fragmentos recuperados mediante Git y sirve para verificar el flujo. El piloto real requiere seleccionar `--provider openai`, indicar los casos con `--case` y autorizar el envío mediante `--allow-code-egress`. La etapa se demostró con el mock. El almacén y el token son locales, la API carece de identidad individual de revisores y el texto original del informe se conserva en SQLite. [Configuración y límites del piloto](validacion-llm.md)
