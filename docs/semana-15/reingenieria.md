# Reingeniería de AdminService · Semana 15

El cambio se limita a la representación interna del horario validado en [AdminService.java](../../Prototipo/src/main/java/pe/uni/seccioncritica/service/AdminService.java#L98-L115). La auditoría previa asistida por IA identificó el candidato al inspeccionar el arreglo y sus consumidores. La caracterización y la refactorización se realizaron sobre el repositorio y se verificaron con Java. El agente LangGraph del proyecto y su proveedor LLM real no participaron en esta etapa.

## Representación original y cambio

`bloque()` interpreta dos horas de formulario, valida la franja, valida el día y devuelve los minutos desde medianoche junto con el día de la semana. El arreglo mutable exigía que cada consumidor recordara que `[0]` era el día, `[1]` el inicio y `[2]` el fin. Los tres valores eran `int`, así que intercambiar índices podía compilar y llegar a persistencia.

### Antes

```java
return new int[]{dia(dia, sesion), desde, hasta};
// Uso en crearSeccion
secciones.crearSesion(id, TipoSesion.TEORIA, teoria[0], teoria[1], teoria[2]);
```

### Después

```java
private record BloqueValidado(int dia, int inicio, int fin) {}

// Resultado de bloque()
return new BloqueValidado(dia(dia, sesion), desde, hasta);
// Uso en crearSeccion
secciones.crearSesion(id, TipoSesion.TEORIA, teoria.dia(), teoria.inicio(), teoria.fin());
```

El record privado mantiene los tipos primitivos y hace explícita la correspondencia entre el dato validado y el parámetro de persistencia. La práctica usa los mismos accesores. El record encapsula el resultado y `bloque()` conserva la responsabilidad de validar. El contrato de repositorio sigue recibiendo día, inicio y fin como enteros.

## Contratos preservados

| Paso | Precondición, orden y resultado |
|---|---|
| Sección | Se valida primero el curso existente, después el nombre de 1 a 30 caracteres y el cupo de 1 a 500. Se busca duplicado usando el nombre normalizado en mayúsculas. Solo después se valida teoría y, si corresponde, práctica. |
| Horas | Cada hora se recorta y se valida como `HH:mm`. Se procesa inicio antes de fin. Si falta una hora o tiene formato incorrecto, el mensaje es «La teoría necesita hora de inicio y de fin.» o su equivalente para práctica. |
| Franja | Si el inicio es anterior a 07:00 o el fin posterior a 22:00, aparece primero el mensaje «La teoría debe estar entre las 07:00 y las 22:00.». Luego se exige que el fin sea posterior al inicio, con «La teoría debe terminar después de empezar.». La práctica usa el mismo orden y su propio prefijo. Se admiten los extremos 07:00 y 22:00. |
| Día | Se valida después de las horas y la franja. Debe estar entre 1 y 7. Si falta o está fuera del intervalo, el mensaje es «La teoría necesita un día.» o «La práctica necesita un día.». |
| Práctica | Un día de práctica nulo significa omitir el bloque completo. Las horas de práctica se ignoran en ese caso, incluso si llegaron incompletas o inválidas. Cuando se informa un día, ambas horas se exigen y se validan. |
| Persistencia | Tras validar todos los bloques se inserta la sección con cupo máximo y disponible iguales, luego la teoría y, cuando existe, la práctica. Un rechazo de validación sucede antes de la primera escritura. `crearSeccion` conserva la API pública, `@Transactional`, las llamadas SQL y los mecanismos de concurrencia. |

## Caracterización y regresión

Se añadieron 11 casos parametrizados o individuales en [FuncionesTest.java](../../Prototipo/src/test/java/pe/uni/seccioncritica/controller/FuncionesTest.java). Ejercitan `POST /admin/secciones` con MockMvc y verifican valores en H2 demo. Cubren ambos bloques con días y minutos diferentes, los límites horarios, el nombre normalizado, el cupo inicial y práctica omitida con y sin horas. Los casos de rechazo confrontan validaciones simultáneas mediante mensajes exactos y comprueban que no se insertó la sección. Las nuevas pruebas usan transacciones de prueba para aislar sus datos. El caso preexistente de publicación en oferta se ejecuta con la transacción habitual del servicio.

| Verificación | Resultado |
|---|---|
| Focalizada antes del cambio | 12 aprobadas, incluidas las 11 nuevas y la prueba preexistente de publicación. 0 omitidas. |
| Misma selección después del cambio | 12 aprobadas, 0 fallidas, 0 errores y 0 omitidas. |
| Única verificación completa | 127 aprobadas, 0 fallidas, 0 errores y 0 omitidas. `BUILD SUCCESS` en 1 min 12 s. |
| ArchUnit | 5 de 5 aprobadas, 0 omitidas. |
| PostgreSQL con Testcontainers | Docker 29.9.3 en modo Linux con imagen `postgres:17`. 18 de 18 aprobadas, 0 omitidas. |
| JaCoCo sobre toda la suite | 95,0082 % de líneas (1161/1222) y 82,8767 % de ramas (363/438). Ambas puertas locales superadas. |

La evidencia queda en los reportes de Surefire y en `Prototipo/target/site/jacoco/jacoco.xml`.

El POM fija los mínimos JaCoCo en **85 % de líneas y 75 % de ramas**. El comparador de cobertura contra un checkout base se ejecuta en CI y requeriría otra verificación completa para reproducirlo localmente. Esta etapa ejecutó una sola verificación completa, sobre el candidato.

## Métricas de mantenibilidad

Se aplicó el mismo procedimiento a las dos revisiones del archivo. El POM auxiliar y su regla McCabe ejecutaron PMD 7.7.0 sobre copias que contenían únicamente `AdminService.java`. El script existente `mantenibilidad.py` calculó LOC e índice de mantenibilidad a partir del XML de PMD y los tokens del código.

| Método | McCabe antes → después | LOC antes → después | MI original antes → después | MI normalizado antes → después |
|---|---:|---:|---:|---:|
| `bloque` | 1 → 1 | 6 → 6 | 111,8 → 112,2 | 65,4 → 65,6 |
| `crearSeccion` | 8 → 8 | 15 → 16 | 86,8 → 85,7 | 50,8 → 50,1 |

La evidencia de mantenibilidad es la eliminación de los accesos posicionales y la misma precedencia de validaciones. El MI aproxima el tamaño y la composición léxica. Su variación por sí sola no mide el coste de identificar qué número representa cada dato.

## Reproducción en PowerShell

Desde la raíz, conserva el código actual mientras preparas una copia de la línea base Java para las pruebas previas:

```powershell
$raiz = (Get-Location).Path
$base = Join-Path $env:TEMP "seccioncritica-base-$([guid]::NewGuid())"
New-Item -ItemType Directory -Path $base | Out-Null
git archive --format=zip -o (Join-Path $base 'base.zip') 42f4fbc Prototipo
Expand-Archive (Join-Path $base 'base.zip') $base
$prueba = 'Prototipo/src/test/java/pe/uni/seccioncritica/controller/FuncionesTest.java'
Copy-Item -LiteralPath (Join-Path $raiz $prueba) -Destination (Join-Path $base $prueba)
$filtro = '-Dtest=FuncionesTest#crearSeccion*+crearCursoYSeccionLosPublicaEnLaOferta'

Push-Location (Join-Path $base 'Prototipo')
.\mvnw.cmd -o -B -ntp $filtro test
Pop-Location

Push-Location Prototipo
.\mvnw.cmd -o -B -ntp $filtro test
docker info --format '{{.ServerVersion}} {{.OSType}}'
docker image inspect postgres:17 --format '{{.Id}}'
.\mvnw.cmd -o -B -ntp clean verify
Pop-Location
git diff --check
```

Se usaron Java 21 y la caché Maven existente. En una instalación sin caché, elimina `-o` para resolver los artefactos fijados por el repositorio. Docker debe tener un daemon Linux accesible para que Testcontainers ejecute PostgreSQL. Revisa `Prototipo/target/surefire-reports` para comprobar omisiones y `Prototipo/target/site/jacoco/jacoco.xml` para la cobertura global.

Con `$raiz` y `$base` del bloque anterior, este procedimiento reproduce PMD e MI sobre ambos snapshots con el mismo POM y regla. Usa el Python ya disponible en `agent/.venv`:

```powershell
$python = Join-Path $raiz 'agent/.venv/Scripts/python.exe'
$env:TOP = '50'
$env:PYTHONUTF8 = '1'
foreach ($prototipo in @((Join-Path $base 'Prototipo'), (Join-Path $raiz 'Prototipo'))) {
    $muestra = Join-Path $env:TEMP "seccioncritica-metricas-$([guid]::NewGuid())"
    $codigo = 'src/main/java/pe/uni/seccioncritica/service'
    $destino = Join-Path $muestra $codigo
    $metrica = Join-Path $muestra 'metricas'
    New-Item -ItemType Directory -Path $destino,$metrica -Force | Out-Null
    Copy-Item -LiteralPath (Join-Path $prototipo "$codigo/AdminService.java") -Destination $destino
    Copy-Item -LiteralPath (Join-Path $prototipo 'metricas/pom.xml'),(Join-Path $prototipo 'metricas/mccabe.xml') -Destination $metrica
    mvn -B -ntp -f (Join-Path $metrica 'pom.xml') pmd:pmd
    & $python (Join-Path $prototipo 'metricas/mantenibilidad.py') (Join-Path $metrica 'target/pmd.xml') |
        Select-String 'AdminService\.(bloque|crearSeccion)\b'
}
```
