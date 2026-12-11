# Demostración de la semana 15 · 10 minutos

Usa el proyecto local de Docker con el proveedor mock. Los endpoints, lecturas Git, runs, revisiones y mediciones son reales. Los escenarios de drift son sintéticos. El piloto con proveedor real se presenta como preparación y requiere una autorización separada. [Configuración del piloto](validacion-llm.md)

## Arquitectura recuperada

**0:00–1:00.** Abre los diagramas de dependencias y secuencia. Señala el límite entre consultas, verificación académica y comando transaccional. Explica por qué la asignación desde espera usa `SKIP LOCKED` y en qué difiere el ingreso a la fila. [Ingeniería inversa](ingenieria-inversa.md)

~~~powershell
git show --oneline --stat 1b4be6a
git show --oneline --stat 88604fb
~~~

## FastAPI y Swagger

**1:00–2:15.** Desde la raíz, conserva los volúmenes del proyecto ya comprobado. El token es local y solo habilita la consulta y revisión de los informes. Elige un valor en la consola.

~~~powershell
$project = 'seccioncritica-agent-stage6'
$env:ARCH_PROVIDER = 'mock'
$env:ARCH_ALLOW_EXTERNAL_LLM = 'false'
Remove-Item Env:ARCH_API_KEY -ErrorAction SilentlyContinue
$env:ARCH_REVIEW_TOKEN = [Net.NetworkCredential]::new('', (Read-Host 'Token local de revisión' -AsSecureString)).Password
docker compose -f agent/compose.yaml -p $project up -d --no-build --pull never --wait
$api = 'http://127.0.0.1:8000'
$mlflow = 'http://127.0.0.1:5000'
Invoke-RestMethod "$api/health"
Start-Process "$api/docs"
~~~

## Consulta Git y tracking

**2:15–4:15.** Presenta el ciclo ReAct, las herramientas permitidas y la salida con SHA y líneas. La respuesta del mock verifica el recorrido del agente y las citas. La interpretación del diseño requiere revisión. Abre el experimento `seccioncritica-arqueologia` en MLflow y busca el `run_id` devuelto.

~~~powershell
$body = @{
    question = '¿Dónde aparece MatriculaCommandService?'
    revision = '42f4fbc'
    category = 'arquitectura'
} | ConvertTo-Json
$analysis = Invoke-RestMethod "$api/analyze" -Method Post -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
$analysis | Select-Object analysis_id, run_id, sha, validation_status, tracking_status, latency_ms, answer
$analysis.evidence | Format-Table sha,path,start_line,end_line
$first = $analysis.evidence[0]
git show "$($first.sha):$($first.path)" | Select-Object -Skip ($first.start_line - 1) -First ($first.end_line - $first.start_line + 1)
Invoke-RestMethod "$mlflow/api/2.0/mlflow/runs/get?run_id=$($analysis.run_id)" | Select-Object -ExpandProperty run
Start-Process $mlflow
~~~

## Decisión humana

**4:15–5:15.** Recupera el informe y pide una corrección del informe de demostración. Muestra `mlflow_sync` y la etiqueta actualizada en el run. Los 12 casos del dataset siguen pendientes.

~~~powershell
$headers = @{ Authorization = "Bearer $env:ARCH_REVIEW_TOKEN" }
$report = "$api/analyses/$($analysis.analysis_id)"
Invoke-RestMethod $report -Headers $headers
$decision = @{ status = 'changes_requested'; notes = 'Explicar qué bloqueos corresponden al comando.' } | ConvertTo-Json
Invoke-RestMethod "$report/review" -Headers $headers -Method Put -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($decision))
Invoke-RestMethod "$report/review" -Headers $headers
~~~

## Dataset DVC

**5:15–6:00.** Muestra el puntero, el hash y las 12 referencias pendientes. La prueba de restauración se hizo en la etapa 3 desde el almacén local. GitHub Actions utiliza una fixture independiente si el archivo oficial falta. [Ficha de revisión](revision-dataset.md)

~~~powershell
$env:DVC_NO_ANALYTICS = 'true'
$env:DVC_SITE_CACHE_DIR = Join-Path (Get-Location) 'agent/.state/dvc-site-cache'
Get-Content agent/datasets/evaluation.jsonl.dvc
.\agent\.venv\Scripts\dvc.exe status agent/datasets/evaluation.jsonl.dvc
Get-FileHash agent/datasets/evaluation.jsonl -Algorithm SHA256
~~~

## Observabilidad y escenarios de drift

**6:00–7:30.** Muestra las métricas del historial local del Compose. Ejecuta la demostración sintética y señala qué cambia entre cohortes. En la etapa 4, la distancia fue 0 con distribuciones iguales y 1 con distribuciones disjuntas. En el contrato ficticio de reservas cambiaron 6 de 20 etiquetas con las entradas fijas. [Distancias, tamaños y runs](observabilidad-drift.md)

~~~powershell
Invoke-RestMethod "$api/metrics/summary?provider=mock" | ConvertTo-Json -Depth 10
docker compose -f agent/compose.yaml -p $project exec -T api python -m app.monitor demo --provider mock
~~~

## Reingeniería y regresión

**7:30–9:00.** Muestra el arreglo original y el record privado. Explica cómo las 12 pruebas focalizadas caracterizaron la misma conducta antes y después. La verificación Java registrada tuvo 127 aprobadas, 0 omitidas, 18 de PostgreSQL y 5 de ArchUnit. JaCoCo midió 95,01 % de líneas y 82,88 % de ramas. [Regresión y métricas](reingenieria.md)

~~~powershell
git show a757c6a -- Prototipo/src/main/java/pe/uni/seccioncritica/service/AdminService.java
Get-Content docs/semana-15/reingenieria.md | Select-String '127 aprobadas|95,0082|82,8767|McCabe'
Get-Content docs/semana-15/docker-ci.md | Select-String 'Pytest local|Pytest en un contenedor'
~~~

## Docker, CI y cierre

**9:00–10:00.** Muestra los dos contenedores y la separación de workflows. La evidencia de Docker confirma persistencia tras reiniciar. Los resultados Python base fueron 31 en Windows y 30 en Linux con una omisión esperada del dataset oficial. El [índice de evidencias](README.md) registra la verificación adicional de esta etapa. GitHub Actions aún no ha ejecutado el nuevo workflow. Termina mostrando los tres IDs preparados para la validación semántica real, con sus referencias aún pendientes.

~~~powershell
docker compose -f agent/compose.yaml -p $project ps
Get-ChildItem .github/workflows/ci.yml,.github/workflows/agent-ci.yml | Select-Object Name
git diff --check
~~~
