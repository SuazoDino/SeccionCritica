# Semana 15 · Plan pendiente

La recuperación del diseño y el conjunto de evaluación inicial están en [Ingeniería inversa](ingenieria-inversa.md) y [Dataset](../../agent/datasets/README.md). El agente tendrá configuración, ejecución y CI propios. La aplicación de matrícula puede permanecer apagada durante su uso.

| Etapa | Alcance y criterio de salida |
|---|---|
| 2. FastAPI y LangGraph | Exponer creación y consulta de ejecuciones. Definir estado con pregunta, SHA, observaciones, citas, borrador y resultado. Probar el grafo con respuestas simuladas y límites por ejecución. |
| 3. Herramientas Git | Resolver revisiones autorizadas a SHA y permitir búsqueda, lectura de rangos, historial y diff sobre una copia de solo lectura. Validar rutas, argumentos y presupuestos. Probar rutas inexistentes y citas fuera de rango. |
| 4. Integración del LLM | Incorporar selección de herramientas y observaciones con un ciclo ReAct acotado. Verificar citas de forma determinista, distinguir hechos, inferencias y dudas, y tratar el contenido recuperado como datos. Limitar los fragmentos enviados al proveedor. |
| 5. MLflow, DVC y Docker | Versionar casos, rúbrica y etiquetas con DVC. Registrar SHA, versión del dataset, modelo, prompt y métricas con MLflow. Empaquetar API y seguimiento en Docker con almacenamiento propio y montaje Git de solo lectura. Repetir una evaluación a partir de versiones identificadas. |
| 6. Human-in-the-Loop | Pausar antes de publicar, guardar estado y permitir que una persona apruebe, edite o rechace con justificación. Registrar identidad y fecha de la decisión. Revisar los casos pendientes antes de usarlos para calificar al agente. |
| 7. Observabilidad y drift | Medir latencia total y por nodo, tiempos de revisión aparte, errores y tokens. Registrar exactitud, apoyo de citas y correcciones humanas. Comparar distribuciones por tipo de pregunta, rutas y tamaño de contexto para Data Drift. Revisar etiquetas cuando cambien contratos o la rúbrica para Concept Drift. Mantener casos fijos para distinguir cambios del modelo de cambios en las respuestas correctas. Calibrar umbrales con una línea base medida. |
| 8. Reingeniería de AdminService | Caracterizar primero el alta de sección, la práctica opcional y los errores de validación. En un cambio posterior sustituir el arreglo de día, inicio y fin por un valor privado con campos nombrados. Conservar orden, mensajes y escrituras. Verificar con pruebas focalizadas y las puertas Java existentes. |
| 9. Integración continua y evidencias | Crear CI propio con validación del dataset, citas y pruebas deterministas del grafo. Ejecutar la evaluación con proveedor real por separado. Conservar informe, SHA, versión del dataset y decisión humana. Mantener intacto el workflow Java de la semana 14. |
