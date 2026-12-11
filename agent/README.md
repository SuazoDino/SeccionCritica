# Agente de arqueología de SeccionCritica

API independiente de la matrícula. Analiza snapshots Git locales y devuelve afirmaciones con citas verificables. Solo requiere Git, Python 3.11 o posterior y las dependencias de `requirements.txt`.

## Instalación y ejecución en PowerShell

Desde la raíz de SeccionCritica, con Python disponible en PATH:

```powershell
Set-Location agent
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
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

`/health` indica que la API responde y qué proveedor usa. `/analyze` devuelve ID de análisis, SHA, respuesta, hechos, evidencias numeradas, inferencias, avisos, recomendaciones, latencia en milisegundos y estado de validación y revisión. Cada afirmación cita IDs de la lista `evidence`. El estado de revisión siempre es `pending`. Las revisiones inválidas o ajenas al historial autorizado reciben HTTP 422. Cuando la revisión ya se resolvió, un límite del grafo o error del proveedor se informa con `validation_status: incomplete` y un motivo en `termination`.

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

La API está pensada para uso local. El MVP carece de autenticación, persistencia de análisis, reanudación de revisión y evaluación automática del dataset. La búsqueda es léxica y la comparación requiere que la ruta exista en ambas revisiones. El filtro por patrones cubre formatos de credenciales reconocibles y no sustituye una revisión del corpus antes de usar un proveedor externo. Las pruebas usan un proveedor local simulado o transporte HTTP en memoria. La calidad del modelo real queda pendiente de evaluación. El dataset y su revisión se describen en [datasets/README.md](datasets/README.md).

## Pruebas del agente

Desde `agent/`:

```powershell
$env:ARCH_PROVIDER = 'mock'
.\.venv\Scripts\python.exe -m unittest discover -s tests -v
```

Referencias de implementación: [Graph API de LangGraph](https://docs.langchain.com/oss/python/langgraph/graph-api) y [pruebas de FastAPI](https://fastapi.tiangolo.com/tutorial/testing/).
