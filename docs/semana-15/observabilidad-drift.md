# Observabilidad y drift · Semana 15

`GET /metrics/summary` lee los runs de análisis del experimento MLflow y usa el estado más reciente de revisión en SQLite. Si falta el registro local de revisión, toma la etiqueta disponible del run. La consulta no crea runs de observabilidad. El comando de demostración guarda sus propios informes. Las ejecuciones históricas, el dataset oficial y el backend Java mantienen sus datos.

## Métricas y cohortes

La respuesta incluye tamaño de muestra, filtros aplicados, cobertura por métrica y advertencias. Los filtros opcionales son `provider`, `model`, `prompt_sha256`, `sha` y `dataset_sha256`. Las métricas se calculan por combinación de proveedor, modelo, prompt y SHA, incluida la separación entre mock y proveedor real. La muestra solo abarca análisis registrados. Los análisis sin tracking y los fallos HTTP previos a resolver la revisión Git quedan fuera.

| Métrica | Definición |
|---|---|
| p50 y p95 | Interpolación lineal en la posición `(n − 1) × percentil` tras ordenar latencias disponibles. La latencia excluye la escritura en MLflow y SQLite. Con n = 1 ambos percentiles coinciden y se advierte muestra pequeña. |
| Tasa de error y timeouts | Terminaciones distintas de `completed` entre terminaciones conocidas. El conteo de timeouts incluye el límite total y el del proveedor cuando se registró su causa. En runs históricos, un `provider_error` sin detalle deja la condición de timeout desconocida. |
| Iteraciones ReAct | Promedio de ejecuciones del nodo de herramienta entre los análisis con el contador disponible. |
| Evidencia insuficiente | Proporción de `insufficient_evidence` entre salidas con validación `valid`, `invalid_citations` o `insufficient_evidence`. Las ejecuciones incompletas se reflejan en la tasa de error. |
| Citas válidas | Identificadores válidos entre válidos más inválidos, para runs con ambos contadores. La validez es estructural y comprueba las referencias Git. |
| Revisión | Conteos de `pending`, `approved`, `rejected` y `changes_requested`. La tasa de aprobación usa como denominador los tres estados de decisión, excluyendo `pending`. |

Una tasa sin denominador o un valor sin medición se devuelve como `null`. Cero indica que hay medición y el conteo o tasa observados es cero. La cobertura informa el número de análisis con cada dato conocido. El criterio de muestra pequeña usa `ARCH_DRIFT_MIN_SAMPLES` como aviso descriptivo.

## Data Drift

Se calcula la **distancia de Jensen–Shannon** como la raíz de la divergencia simétrica frente a la distribución media, con logaritmos en base 2. Usa la unión de las categorías de ambas ventanas. Una categoría ausente en una ventana tiene frecuencia cero allí. La distancia vale 0 con distribuciones iguales y 1 con distribuciones disjuntas. Mide cambio de distribución. Por sí sola no prueba significación estadística, deterioro de calidad ni causalidad.

- **Categoría.** Etiqueta opcional de la petición. El evaluador la pasa desde el dataset. Las consultas sin etiqueta quedan como dato desconocido.
- **Longitud de consulta.** Caracteres de la pregunta normalizada. Intervalos fijos con cortes en 40, 80 y 160.
- **Contexto.** Caracteres de los fragmentos admitidos en el contexto. Intervalos fijos con cortes en 1, 500, 2000 y 8000. Cero caracteriza una ejecución sin fragmentos registrados.
- **Componentes.** Prefijos del código, pruebas, documentación, recursos o compilación derivados de los fragmentos observados. Cada análisis contribuye una vez por componente distinto. Un conjunto vacío cuenta como `sin_componentes`. La comparación usa distribuciones marginales y puede ocultar cambios en combinaciones o dentro de un intervalo.

Con menos de `ARCH_DRIFT_MIN_SAMPLES` observaciones disponibles por ventana y característica, se muestra `insufficient` y la distancia es `null`. Los valores de demostración son **5** observaciones y alerta si la distancia es **≥ 0,30**, configurables con `ARCH_DRIFT_MIN_SAMPLES` y `ARCH_DRIFT_THRESHOLD`. Son decisiones de esta demostración. Para una serie operativa hacen falta ventanas representativas y calibración con datos propios. Los runs de la etapa 3 carecen de esta telemetría de entrada y conservan sus campos como desconocidos. Las comparaciones reales usan ventanas consecutivas de una sola cohorte y registran los IDs de sus runs.

## Cambio semántico controlado

La política ficticia de una sala libera una reserva sin registro de llegada al alcanzar 30 minutos en la versión anterior y 60 en la posterior. El fixture mantiene las mismas 20 entradas y compara las etiquetas esperadas de ambas políticas. Se registran como `synthetic` los pares, IDs y el cambio observado. Ninguna regla de matrícula ni respuesta del dataset oficial se usa como etiqueta de esta prueba.

| Hipótesis | Qué permite distinguirla |
|---|---|
| Cambio semántico | Cambia la referencia correcta para la misma entrada tras un cambio documentado de contrato. El fixture muestra este caso. |
| Regresión del proveedor o modelo | Se conserva una referencia aprobada y se comparan proveedores o versiones manteniendo pregunta, revisión y prompt fijos. |
| Efecto de prompt | Se conserva la referencia y se cambia solo la versión de prompt, con modelo, entradas y revisión fijos. |
| Data Drift | Cambia la distribución de entradas u observaciones. Se mide por separado de las etiquetas esperadas y de las salidas. |

En el fixture no intervienen un proveedor ni un prompt, de modo que regresión y cambio de prompt se registran como no evaluados. Para afirmar Concept Drift real en SeccionCritica se requieren referencias aprobadas, entradas comparables, evidencia del cambio de contrato y cobertura suficiente.

## Demostración en PowerShell

Desde la raíz, con [el entorno de la etapa 3](mlops.md) disponible:

```powershell
Set-Location agent
$env:ARCH_PROVIDER = 'mock'
$env:ARCH_DRIFT_THRESHOLD = '0.30'
$env:ARCH_DRIFT_MIN_SAMPLES = '5'
.\.venv\Scripts\python.exe -m app.monitor demo --provider mock
```

El comando genera cuatro runs en `seccioncritica-arqueologia`: resumen de observabilidad, Data Drift estable, Data Drift controlado y Concept Drift sintético. Cada resultado incluye el `run_id`. En MLflow filtra por `kind` y `source` para localizar los informes JSON. Las simulaciones aparecen con `source=synthetic`; sus campos de SHA, proveedor y modelo quedan sin asignar porque no se ejecutó un análisis para ellas.

Para consultar el endpoint, inicia la API y haz la petición desde otra consola. El endpoint puede leer el histórico aunque el tracking de nuevos análisis esté desactivado:

```powershell
.\.venv\Scripts\python.exe -m uvicorn app.main:app --host 127.0.0.1 --port 8000
# En otra consola
Invoke-RestMethod 'http://127.0.0.1:8000/metrics/summary?provider=mock' | ConvertTo-Json -Depth 8
```

Para comparar las dos ventanas temporales más recientes de una cohorte registrada, ejecuta desde `agent/`:

```powershell
.\.venv\Scripts\python.exe -m app.monitor data-real --provider mock --sha 42f4fbc5db3efc990bdf3d7207642bc3ce93c8dd --window-size 5
```

Si el filtro selecciona varias versiones de modelo o prompt, añade `--model` y `--prompt-sha256` con los valores devueltos por el resumen. Con la telemetría histórica disponible, este comando devuelve métricas de entrada insuficientes. Cada nueva petición con tracking activado registra longitud, contexto y componentes; `category` es opcional en `POST /analyze`.

Abre la interfaz de MLflow desde `agent/`:

```powershell
$mlflowRoot = (Resolve-Path .state/mlflow).Path.Replace('\','/')
.\.venv\Scripts\mlflow.exe ui --backend-store-uri "sqlite:///$mlflowRoot/tracking.sqlite3" --host 127.0.0.1 --port 5000
```

## Resultados obtenidos

Se leyeron **12 análisis registrados del mock**, con el mismo modelo `deterministic-v1` y la misma versión de prompt.

| Revisión | n | p50 / p95 (ms) | Evidencia insuficiente | Citas válidas / evaluadas |
|---|---:|---:|---:|---:|
| `42f4fbc` | 10 | 242,5 / 502,2 | 9 de 10 | 1 de 1 |
| `1b4be6a` | 1 | 266 / 266 | 1 de 1 | 0 de 0 |
| `88604fb` | 1 | 266 / 266 | 1 de 1 | 0 de 0 |

En esas cohortes se observaron cero errores de terminación y cero timeouts. Los 12 informes seguían pendientes, de modo que la tasa de aprobación quedó sin estimar. El promedio ReAct fue de 0,1 iteraciones para `42f4fbc` y 0 en las otras revisiones.

| Demostración | Resultado medido |
|---|---|
| Data Drift estable | 20 observaciones por ventana, distancia 0 en las cuatro características y cero alertas. |
| Data Drift controlado | 20 observaciones por ventana, distancia 1 en las cuatro características y cuatro alertas. |
| Concept Drift sintético | Cambiaron 6 de 20 etiquetas esperadas para las mismas entradas. Distancia de entrada 0 en las cuatro características. |

Runs locales de la demostración verificada, en orden de ejecución:

- Observabilidad sobre el histórico · `9a8d430372084e8b8ad7ed47cd370f2e`
- Data Drift estable · `df9da901054548ab896967276efbb3a2`
- Data Drift controlado · `4d7a29bd807c4472b0835de2405a12f6`
- Concept Drift sintético · `ba0e5da0e2b1451c9b83ed107547f64d`

La prueba opcional `PersistentDemoTests` registra la demostración contra el almacén local. Para ejecutarla junto con las pruebas Python del agente:

```powershell
$env:ARCH_RUN_OBSERVABILITY_DEMO = '1'
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
Remove-Item Env:ARCH_RUN_OBSERVABILITY_DEMO
```
