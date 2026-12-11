# Conjunto de evaluación de arqueología de código

[Dataset JSONL](evaluation.jsonl) con 12 casos de arquitectura, reglas de negocio, concurrencia, evolución histórica, contratos y evidencia insuficiente. Cada línea representa un caso UTF-8 independiente.

| Campo | Contenido |
|---|---|
| `id` | Identificador estable y único. |
| `category` | Familia de la pregunta. |
| `question` | Pregunta que se entrega al agente. |
| `expected_answer` | Respuesta de referencia pendiente de revisión humana. |
| `source_commit` | SHA completo de la revisión a consultar. |
| `evidence` | Lista de objetos con `path`, `start_line` y `end_line`. Las rutas son relativas a la raíz Git. Los extremos son inclusivos y empiezan en 1. Todas las citas se resuelven en `source_commit`. |
| `review_status` | Estado de revisión humana. Los 12 casos comienzan en `pending`. |

En una ejecución posterior, entregar al agente solo la pregunta y la revisión. Comparar su salida con la respuesta de referencia y la evidencia después de la revisión humana del caso. Evaluar si las afirmaciones son correctas según el SHA, si las citas aportan respaldo y si la respuesta reconoce cuándo falta evidencia. En los casos históricos, exigir atribución a la revisión indicada. Para las preguntas de evidencia insuficiente, comprobar que el agente identifica el dato faltante sin deducirlo de un valor por defecto o de una sola prueba.

La validación automática puede comprobar estructura, IDs, existencia de commits y rangos de citas. El juicio sobre el apoyo semántico de las citas y las diferencias de interpretación queda a cargo de una persona. Más adelante se versionarán con DVC el conjunto y la rúbrica, y se asociarán los resultados en MLflow al SHA, modelo, prompt y versión del conjunto. Los casos pendientes sirven para explorar y revisar el flujo. Su puntuación queda pendiente hasta la aprobación humana.
