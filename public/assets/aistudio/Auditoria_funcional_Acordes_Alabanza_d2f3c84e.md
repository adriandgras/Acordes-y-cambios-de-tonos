# Auditoría funcional y plan de corrección --- Acordes Alabanza

**Repositorio:** `adriandgras/Acordes-y-cambios-de-tonos`\
**Rama revisada:** `main`\
**Commit consultado:** `d3bd03497b1da6581b0aac1148a8ff91dcda1751`\
**Tipo de revisión:** análisis estático del código fuente\
**Estado:** diagnóstico; no se han modificado archivos ni ejecutado la
aplicación en un emulador.

------------------------------------------------------------------------

## 1. Resumen ejecutivo

Durante la revisión se identificaron varios riesgos funcionales que
conviene corregir y verificar antes de considerar estable la aplicación.

  -------------------------------------------------------------------------
  Prioridad               Hallazgo                  Posible consecuencia
  ----------------------- ------------------------- -----------------------
  P0 --- Bloqueante       Configuración de Google   El proyecto podría no
  condicional             Services y                compilar en un clon
                          `default_web_client_id`   limpio si falta la
                                                    configuración Firebase
                                                    necesaria.

  P1 --- Alta             La transposición rápida   La tonalidad registrada
                          puede conservar la        puede no coincidir con
                          tonalidad original al     los acordes guardados.
                          guardar                   

  P1 --- Alta             Importación de copia de   Una interrupción puede
                          seguridad en modo         dejar el repertorio
                          `REPLACE` no recuperable  vacío o incompleto.

  P2 --- Media            Lotes de Firestore pueden Eliminación de
                          superar el límite de      etiquetas o
                          operaciones               reordenamiento fallidos
                                                    con conjuntos grandes.

  P2 --- Media            Guardado diferido de la   El último cambio puede
                          transposición preferida   perderse al salir
                                                    rápidamente de la
                                                    pantalla.

  P2 --- Media            Migración offline-nube    Migración incompleta y
                          oculta o maneja mal       mensajes de estado
                          ciertos errores           incorrectos.

  P3 --- Menor            Limpiar el transpositor   Una nueva canción puede
                          no restablece la          heredar la tonalidad de
                          tonalidad                 la anterior.
  -------------------------------------------------------------------------

**Importante:** los hallazgos son hipótesis sustentadas por lectura del
código. Salvo que se indique lo contrario, deben reproducirse con
pruebas antes de clasificarlos como defectos confirmados. La prioridad
P0 de compilación es condicional a que el entorno de compilación no
aporte los archivos de configuración que no están en el repositorio.

------------------------------------------------------------------------

## 2. Hallazgos detallados

### 2.1. Configuración de Google Services y compilación desde un clon limpio

**Prioridad:** P0 condicional --- bloqueante de compilación.\
**Archivos revisados:** `AuthHelper.kt`, `strings.xml`, configuración
Gradle y árbol del repositorio.

Se observó una referencia a `R.string.default_web_client_id`, mientras
que no se encontró una definición manual de ese recurso en `strings.xml`
ni un `google-services.json` en el repositorio consultado.

El recurso `default_web_client_id` normalmente es generado por el plugin
de Google Services a partir de la configuración Firebase. Por ello, la
ausencia del archivo de configuración puede provocar un fallo de
compilación o una configuración incompleta, dependiendo del entorno y de
cómo se inyecten los secretos.

**Instrucciones de corrección:**

1.  Revisar `app/build.gradle.kts` y los plugins Gradle aplicados.
2.  Confirmar si el proyecto utiliza el plugin
    `com.google.gms.google-services`.
3.  Comprobar cómo obtiene el proyecto `google-services.json` en el
    entorno local y en CI.
4.  No introducir credenciales ni archivos privados en el repositorio
    público.
5.  Si la configuración se inyecta durante CI, documentar y validar ese
    paso.
6.  Añadir una comprobación previa que explique claramente qué
    configuración falta.
7.  Ejecutar una compilación limpia desde un clon nuevo, además de la
    compilación habitual.

**Criterio de aceptación:**

-   Un clon limpio puede compilar cuando se le proporciona la
    configuración documentada.
-   Si falta la configuración, el fallo es temprano, explícito y
    comprensible.
-   No se incluyen secretos Firebase privados ni credenciales de firma
    en Git.

### 2.2. La transposición rápida puede guardar una tonalidad incorrecta

**Prioridad:** P1 --- alta.\
**Archivos revisados:** `QuickTransposeScreen.kt`, `AppNavigation.kt`,
`SongEditorViewModel.kt`.

El flujo observado pasa el contenido y la tonalidad original al editor.
Si el encabezado del texto conserva la tonalidad original, pero los
acordes ya fueron transportados, el editor puede volver a detectar la
tonalidad antigua y guardarla como metadato.

**Ejemplo de reproducción:**

1.  Pegar una canción cuyo encabezado indica A.
2.  Transportar los acordes dos semitonos hacia arriba.
3.  Comprobar que los acordes resultantes corresponden a B.
4.  Guardar en el repertorio.
5.  Abrir la canción guardada y comprobar su tonalidad registrada.

**Resultado esperado:** la tonalidad guardada debe corresponder al
contenido final. El comportamiento no debe depender de volver a
interpretar un encabezado obsoleto.

**Instrucciones de corrección:**

1.  Seguir el flujo completo desde el botón de guardar de
    `QuickTransposeScreen`.
2.  Determinar qué representa exactamente `originalKey` en cada etapa:
    tonalidad de origen o tonalidad actual.
3.  Separar explícitamente `sourceKey` y `currentKey` si ambas son
    necesarias.
4.  Al guardar, enviar al editor la tonalidad efectiva del contenido ya
    transportado.
5.  Evitar que el editor sobrescriba un valor explícito con una
    detección automática basada en texto desactualizado.
6.  Mantener la detección automática solo como valor inicial cuando no
    exista un metadato fiable.
7.  Añadir pruebas unitarias del traspaso de estado y una prueba de
    interfaz del recorrido completo.

**Casos de prueba mínimos:**

-   A → B, guardar y reabrir.
-   C → Bb, guardar y reabrir.
-   Una tonalidad menor, por ejemplo F#m → G#m.
-   Transposición de cero semitonos.
-   Texto sin encabezado de tonalidad.
-   Encabezado con formato no reconocido.
-   Cambio de tonalidad varias veces antes de guardar.

**Criterio de aceptación:** el valor de tonalidad que muestra el detalle
de la canción coincide con la tonalidad real del contenido guardado, sin
importar el formato del encabezado original.

### 2.3. Importación `REPLACE` puede dejar el repertorio incompleto

**Prioridad:** P1 --- alta.\
**Archivo revisado:** `RepertoireRepository.kt`, método
`applyBackupImport`.

El flujo observado elimina los documentos existentes y luego crea los
nuevos. Si una operación falla a mitad del proceso, el usuario puede
quedarse con un repertorio parcial.

**Instrucciones de corrección:**

1.  Validar completamente el archivo antes de tocar los datos actuales.
2.  Construir y verificar en memoria el conjunto final de canciones y
    etiquetas.
3.  Diseñar una estrategia de reemplazo recuperable:
    -   conservar una copia temporal del estado anterior, o
    -   importar primero a una zona temporal y cambiar el estado activo
        al terminar, o
    -   usar lotes/transacciones cuando el tamaño y las restricciones de
        Firestore lo permitan.
4.  No asumir que una única transacción puede abarcar una importación
    ilimitada.
5.  Tener en cuenta límites de operaciones, tamaño de solicitud y
    límites de transacciones de Firestore.
6.  Si falla la importación, conservar o restaurar el estado anterior.
7.  Mostrar un resultado inequívoco: importación completada, cancelada o
    fallida.
8.  No cerrar el diálogo ni mostrar éxito antes de confirmar que todas
    las operaciones necesarias terminaron.

**Casos de prueba mínimos:**

-   Reemplazo pequeño correcto.
-   Reemplazo grande dividido en lotes.
-   Pérdida de conexión durante la importación.
-   Error al escribir una canción.
-   Error al escribir una etiqueta.
-   Cancelación del usuario antes de confirmar.
-   Reintento después de un fallo.
-   Verificación de que el repertorio anterior sigue disponible si el
    proceso falla.

**Criterio de aceptación:** ningún fallo intermedio debe destruir
silenciosamente los datos anteriores. El proceso debe poder recuperarse
o informar con precisión qué ocurrió.

### 2.4. Límite de operaciones de los lotes de Firestore

**Prioridad:** P2 --- media.\
**Archivo revisado:** `RepertoireRepository.kt`, operaciones de
eliminación de etiquetas y reordenamiento.

Se observó el uso de lotes para actualizar documentos relacionados.
Firestore limita el número de escrituras de un lote, por lo que una
operación que afecte a muchas canciones o etiquetas puede superar ese
límite.

**Instrucciones de corrección:**

1.  Contar las escrituras que requiere cada operación antes de
    ejecutarla.
2.  Dividir operaciones grandes en lotes seguros, respetando los límites
    vigentes de Firestore.
3.  No considerar la operación completa como exitosa hasta confirmar
    todos los lotes.
4.  Diseñar el proceso para que pueda reintentarse sin duplicar ni
    corromper datos.
5.  Si se necesita consistencia total entre documentos, diseñar un
    protocolo de migración por etapas o una operación recuperable; no
    asumir atomicidad entre lotes independientes.
6.  Mostrar al usuario un error comprensible si la operación no puede
    completarse.

**Casos de prueba mínimos:**

-   Etiqueta asignada a pocas canciones.
-   Etiqueta asignada a más de 500 canciones.
-   Reordenamiento de más de 500 etiquetas, si la interfaz y el modelo
    permiten ese volumen.
-   Fallo de red entre lotes.
-   Reintento tras un fallo parcial.

**Criterio de aceptación:** las operaciones funcionan con conjuntos
grandes y no dejan relaciones inconsistentes cuando falla un lote.

### 2.5. Guardado diferido de la transposición preferida

**Prioridad:** P2 --- media.\
**Archivo revisado:** `SongDetailViewModel.kt`.

Se observó un guardado diferido de aproximadamente 450 ms. Si el usuario
cambia la transposición y abandona la pantalla antes de que la escritura
se ejecute o termine, existe riesgo de que el último valor no persista.
También debe verificarse cómo se informa un fallo de escritura.

**Instrucciones de corrección:**

1.  Revisar el uso de `viewModelScope`, `Job` y cancelación de tareas.
2.  Separar el valor temporal mostrado en pantalla del valor confirmado
    por el repositorio.
3.  Asegurar que el último cambio se guarde antes de abandonar el flujo,
    o que exista una estrategia fiable de persistencia pendiente.
4.  Evitar bloquear la interfaz esperando una operación de red.
5.  No mostrar el nuevo valor como definitivamente guardado si la
    escritura ha fallado.
6.  Informar al usuario y permitir reintentar.
7.  Evitar escrituras redundantes cuando el valor no haya cambiado.

**Casos de prueba mínimos:**

-   Cambiar la transposición y esperar más de 450 ms.
-   Cambiarla y salir inmediatamente.
-   Cambiarla varias veces rápidamente.
-   Salir sin conexión.
-   Volver a abrir la canción después de un fallo.
-   Verificar que el valor final, no uno intermedio, queda persistido.

**Criterio de aceptación:** el último valor confirmado se conserva y los
errores de persistencia no quedan ocultos.

### 2.6. Migración entre modo offline y cuenta en la nube

**Prioridad:** P2 --- media.\
**Archivo revisado:** `AppNavigation.kt` y repositorios relacionados.

Se observó que ciertos errores de lectura pueden transformarse en una
lista vacía y que el diálogo de migración puede cerrarse aun cuando la
importación no haya terminado correctamente.

**Instrucciones de corrección:**

1.  Diferenciar claramente entre una colección vacía y un error de
    lectura.
2.  No convertir errores de red o permisos en una lista vacía sin
    conservar el estado de error.
3.  Mantener el diálogo abierto mientras la migración está en curso.
4.  Cerrar el diálogo solo después de confirmar el resultado.
5.  No borrar los datos offline hasta confirmar que los datos se
    copiaron y verificaron en la nube.
6.  Evitar duplicados si el usuario reintenta una migración.
7.  Definir cómo se resuelven conflictos entre canciones locales y
    remotas con el mismo identificador.
8.  Informar qué datos se migraron y cuáles no.

**Casos de prueba mínimos:**

-   Migración sin canciones.
-   Migración con canciones y etiquetas.
-   Usuario sin conexión.
-   Error de permisos de Firestore.
-   Cierre o interrupción durante la migración.
-   Reintento después de un fallo.
-   Migración repetida.
-   Cuenta distinta con datos offline preexistentes.

**Criterio de aceptación:** nunca se eliminan los datos de origen antes
de verificar el destino y el usuario siempre conoce el resultado real.

### 2.7. El botón Limpiar no restablece la tonalidad

**Prioridad:** P3 --- menor.\
**Archivo revisado:** `QuickTransposeScreen.kt`.

El botón de limpieza restablece el texto y el desplazamiento de
semitonos, pero no parece restablecer `originalKey`.

**Instrucciones de corrección:**

1.  Definir una única función de reinicio del estado del transpositor.
2.  Restablecer texto, tonalidad, semitonos y cualquier metadato
    derivado.
3.  Reutilizar esa función desde el botón Limpiar y desde cualquier
    acción que deba iniciar una sesión nueva.
4.  No borrar preferencias persistentes del usuario si no forman parte
    del estado temporal.

**Casos de prueba mínimos:**

-   Pegar una canción en A, limpiar y pegar otra sin tonalidad.
-   Cargar una muestra, limpiar y pegar otra canción.
-   Limpiar varias veces.
-   Verificar que no se hereda el estado de la canción anterior.

**Criterio de aceptación:** una sesión nueva del transpositor no hereda
datos de la canción anterior.

------------------------------------------------------------------------

## 3. Cobertura de pruebas observada

En el árbol consultado existen pruebas unitarias para lógica de
transposición, formato del editor y gestión de copias de seguridad.
También hay una prueba instrumentada de contexto de aplicación y una
prueba Robolectric básica.

No se encontraron pruebas automatizadas suficientes para validar los
recorridos completos descritos en este informe. Tampoco se observaron
ejecuciones de GitHub Actions en el endpoint consultado ni una carpeta
`.github/workflows` en la rama revisada.

Esto no demuestra que no existan pruebas externas o privadas; describe
únicamente lo visible en el repositorio consultado.

### Pruebas que deberían añadirse

-   Transposición rápida → editor → guardado → detalle → reapertura.
-   Creación, edición y eliminación de canciones.
-   Creación, asignación, eliminación y reordenamiento de etiquetas.
-   Persistencia de la tonalidad preferida.
-   Importación y exportación de copias de seguridad.
-   Migración offline-nube y recuperación de errores.
-   Funcionamiento sin conexión y recuperación al reconectar.
-   Pruebas de UI con Compose para las acciones principales.
-   Pruebas de repositorio con Firebase Emulator Suite cuando sea
    aplicable.

------------------------------------------------------------------------

## 4. Plan de trabajo recomendado

### Fase 1 --- Reproducir y establecer una línea base

1.  Registrar el commit exacto que se va a probar.
2.  Compilar desde un clon limpio con la configuración documentada.
3.  Ejecutar todas las pruebas existentes.
4.  Instalar la aplicación en un emulador Android compatible.
5.  Registrar logs, capturas y pasos exactos de cada fallo.
6.  No mezclar correcciones hasta disponer de una reproducción o una
    prueba automatizada.

### Fase 2 --- Corregir los problemas de mayor impacto

1.  Resolver la configuración de compilación y autenticación.
2.  Corregir la tonalidad que se transfiere desde el transpositor
    rápido.
3.  Hacer recuperable la importación `REPLACE`.
4.  Corregir el manejo de errores de migración offline-nube.

### Fase 3 --- Robustez y escalabilidad

1.  Dividir lotes grandes de Firestore.
2.  Garantizar la persistencia de la última transposición.
3.  Unificar el reinicio del estado del transpositor.
4.  Añadir pruebas de regresión para cada corrección.

### Fase 4 --- Validación final

1.  Ejecutar pruebas unitarias.
2.  Ejecutar pruebas instrumentadas y de UI.
3.  Ejecutar pruebas con Firebase Emulator Suite.
4.  Compilar una variante de release.
5.  Probar los recorridos principales en un emulador Android.
6.  Verificar que no se introdujeron regresiones.
7.  Entregar un informe con resultados, logs y commit final.

------------------------------------------------------------------------

## 5. Instrucciones para un agente de programación

Los siguientes prompts están diseñados para copiarse individualmente en
un agente de programación con acceso al repositorio. Deben ejecutarse en
orden. Cada prompt limita el alcance, exige pruebas y prohíbe cambios no
relacionados.

### Prompt 0 --- Revisión previa y reglas de trabajo

``` text
Actúa como ingeniero Android sénior especializado en Kotlin, Jetpack Compose,
Firebase Authentication, Cloud Firestore y pruebas automatizadas.

Repositorio: adriandgras/Acordes-y-cambios-de-tonos
Rama inicial: main

Antes de modificar nada:
1. Comprueba la rama y el commit actual.
2. Lee el código real de los archivos afectados; no te bases únicamente en este informe.
3. Comprueba si el código ha cambiado desde el commit auditado.
4. Ejecuta las pruebas existentes y registra el resultado inicial.
5. Identifica cómo se suministra la configuración Firebase al entorno de compilación.
6. No publiques secretos, tokens, claves privadas ni archivos de firma.
7. No cambies versiones de dependencias, minSdk, arquitectura o diseño visual
   salvo que sea imprescindible y lo justifiques.

Trabaja en una rama separada. No hagas merge ni publiques cambios sin autorización.
No afirmes que una prueba pasó si no la ejecutaste.
Si un hallazgo no se reproduce, explica la evidencia y no introduzcas una
corrección especulativa.

Al terminar cada tarea, entrega:
- causa raíz;
- archivos modificados;
- solución aplicada;
- pruebas ejecutadas y resultados;
- limitaciones pendientes;
- commit creado, si corresponde.

No continúes con la siguiente tarea hasta completar y verificar la actual.
```

### Prompt 1 --- Compilación limpia y configuración Firebase

``` text
Investiga y corrige exclusivamente los problemas de compilación/configuración
relacionados con Google Services y el recurso default_web_client_id.

Revisa AuthHelper.kt, app/build.gradle.kts, los archivos Gradle raíz,
strings.xml y el mecanismo de configuración Firebase del proyecto.

Determina si default_web_client_id debe ser generado por Google Services y
cómo se proporciona google-services.json en desarrollo y CI.

Requisitos:
- No inventes un client ID.
- No añadas credenciales reales al repositorio.
- No desactives Google Sign-In para ocultar el error.
- No introduzcas valores de producción ficticios.
- Si se necesita configuración externa, documenta exactamente cómo debe
  suministrarse y valida su presencia antes de compilar.
- Conserva la posibilidad de compilar en CI mediante secretos o archivos
  protegidos, sin imprimir su contenido en logs.

Ejecuta una compilación limpia con la configuración disponible y, si es
posible, otra prueba controlada sin configuración para verificar que el
mensaje de error sea claro.

No declares el problema resuelto sin mostrar el resultado de Gradle.
```

### Prompt 2 --- Corregir tonalidad al guardar desde transposición rápida

``` text
Corrige exclusivamente el flujo funcional de QuickTransposeScreen hacia
SongEditorViewModel para que la tonalidad guardada corresponda a los acordes
que realmente se guardan.

Archivos de referencia:
- QuickTransposeScreen.kt
- AppNavigation.kt
- SongEditorViewModel.kt
- ChordTransposer.kt y sus pruebas

Investiga la causa exacta. Distingue explícitamente:
- tonalidad original de la canción;
- tonalidad actual después de transportar;
- tonalidad detectada automáticamente;
- tonalidad final que se guardará.

No permitas que un encabezado antiguo sobrescriba una tonalidad final válida.
Si el estado necesita dos propiedades distintas, nómbralas de forma inequívoca
y evita reutilizar originalKey para significados diferentes.

Añade pruebas para:
- A → B;
- C → Bb;
- F#m → G#m;
- cero semitonos;
- encabezado ausente;
- encabezado no reconocido;
- varias transposiciones consecutivas antes de guardar.

Añade una prueba del flujo de transferencia de datos al editor. Si la
infraestructura permite pruebas Compose, prueba también la acción de guardar.

No cambies el algoritmo musical general si no es necesario. No alteres el
formato de las canciones existentes ni la compatibilidad de datos.

Criterio de aceptación:
la tonalidad mostrada después de guardar y reabrir coincide con la tonalidad
efectiva del contenido, y las pruebas de regresión pasan.
```

### Prompt 3 --- Hacer recuperable la importación REPLACE

``` text
Corrige exclusivamente la seguridad funcional de la importación de copias de
seguridad en modo REPLACE.

Revisa BackupManager, SettingsViewModel y RepertoireRepository, incluyendo
cómo se escriben canciones y etiquetas en Firestore.

Problema a investigar:
el flujo actual puede borrar documentos existentes antes de terminar de
importar los nuevos. Un fallo intermedio podría dejar el repertorio parcial.

Diseña una estrategia recuperable compatible con los límites reales de
Firestore. No asumas que una sola transacción puede contener una importación
de tamaño ilimitado ni que varios lotes independientes son atómicos.

Requisitos:
1. Validar todo el archivo antes de modificar datos.
2. Preparar el conjunto final y comprobar sus relaciones.
3. Conservar una vía de recuperación del repertorio anterior.
4. No borrar el estado anterior hasta verificar el nuevo estado.
5. Manejar fallos parciales, reintentos y cancelación.
6. No mostrar éxito antes de completar y verificar la operación.
7. Mostrar mensajes claros de éxito y error.
8. Mantener compatibilidad con el formato de copia de seguridad actual, o
   documentar y probar cualquier migración necesaria.

Añade pruebas para éxito, archivo inválido, desconexión, fallo de escritura,
fallo entre lotes y reintento.

No sacrifiques datos existentes para simplificar la implementación.
Entrega un análisis de límites y garantías de la solución.
```

### Prompt 4 --- Lotes grandes de Firestore

``` text
Revisa y corrige las operaciones de RepertoireRepository que actualizan muchos
documentos, especialmente deleteTag y reorderTags.

Comprueba el número real de escrituras que puede generar cada operación y
respeta los límites vigentes de Cloud Firestore.

Requisitos:
- Dividir operaciones grandes en lotes seguros.
- No exceder el límite de escrituras por lote.
- Detectar y gestionar fallos entre lotes.
- Hacer que los reintentos sean seguros e idempotentes cuando sea posible.
- No informar éxito hasta completar todos los lotes.
- No dejar relaciones de tagIds inconsistentes.
- Si no es posible garantizar atomicidad entre lotes, documentar el protocolo
  de recuperación y el estado que verá el usuario.

Añade pruebas con conjuntos pequeños y con más de 500 documentos afectados,
usando Firebase Emulator Suite o una abstracción de repositorio verificable.

No cambies las reglas de Firestore ni el modelo de datos salvo que sea
imprescindible y esté justificado.
```

### Prompt 5 --- Persistencia de transposición preferida

``` text
Investiga y corrige exclusivamente la persistencia de preferredSemitones y
spellingPreference en SongDetailViewModel.

Comprueba el guardado diferido, la cancelación de coroutines y el ciclo de vida
del ViewModel.

Objetivo:
el último cambio que el usuario realiza debe persistirse de forma fiable y
los errores de escritura deben ser visibles.

Requisitos:
- Evitar que un cambio reciente se pierda al abandonar la pantalla.
- Evitar guardar valores intermedios obsoletos.
- No bloquear la interfaz durante una operación de red.
- Separar estado provisional y estado confirmado si hace falta.
- Informar de errores y permitir reintento.
- No realizar escrituras redundantes cuando el valor no cambia.

Prueba:
- esperar más que el debounce;
- salir inmediatamente después del cambio;
- realizar varios cambios rápidos;
- desconectarse antes de guardar;
- reabrir después de un error;
- comprobar que se conserva el último valor correcto.

No elimines el debounce sin analizar el impacto en rendimiento y escrituras.
```

### Prompt 6 --- Migración offline-nube

``` text
Corrige exclusivamente la migración del repertorio offline a una cuenta
Firebase.

Revisa AppNavigation.kt, LocalRepertoireStore y ambos repositorios.

Investiga especialmente:
- errores convertidos en listas vacías;
- cierre del diálogo antes de confirmar el resultado;
- borrado prematuro de datos locales;
- duplicados en reintentos;
- conflictos de IDs;
- diferencias entre una colección realmente vacía y una lectura fallida.

Requisitos:
1. Mantener intactos los datos de origen hasta verificar el destino.
2. Distinguir estados loading, success, empty y error.
3. No cerrar el diálogo durante una migración activa.
4. Mostrar el resultado real.
5. Permitir reintentos seguros.
6. Definir y probar la resolución de conflictos.
7. Evitar duplicados si se repite el proceso.
8. No migrar datos a una cuenta distinta sin confirmación explícita.

Añade pruebas para migración vacía, migración normal, desconexión, permisos
denegados, fallo parcial, reintento y datos locales preexistentes.

No cambies el comportamiento de autenticación fuera de lo necesario.
```

### Prompt 7 --- Reinicio completo del transpositor rápido

``` text
Corrige exclusivamente el estado del botón Limpiar de QuickTransposeScreen.

Crea una única operación de reinicio del estado temporal que restablezca todos
los campos derivados de la canción actual, incluidos texto, tonalidad detectada
y semitonos.

Comprueba qué estados son temporales y cuáles son preferencias persistentes.
No borres preferencias globales del usuario.

Añade pruebas para limpiar después de pegar una canción, después de cargar la
muestra, después de transportar y después de limpiar repetidamente.

Criterio de aceptación:
ningún dato derivado de una canción anterior debe afectar a la siguiente.
```

### Prompt 8 --- Pruebas integrales y regresión

``` text
Realiza una revisión de regresión de la aplicación después de las correcciones.

No introduzcas nuevas funciones ni cambios visuales.

Ejecuta y documenta:
1. Compilación limpia debug.
2. Pruebas unitarias.
3. Pruebas instrumentadas disponibles.
4. Pruebas Compose/UI de los recorridos críticos.
5. Pruebas de repositorios con Firebase Emulator Suite.
6. Compilación release, si la configuración segura está disponible.

Recorridos obligatorios:
- iniciar sesión y cerrar sesión;
- continuar offline;
- crear, editar y eliminar canción;
- transponer rápidamente y guardar;
- reabrir canción y comprobar tonalidad;
- guardar y recuperar tonalidad preferida;
- crear, asignar, eliminar y reordenar etiquetas;
- exportar e importar copia de seguridad;
- reemplazar repertorio con éxito y con fallo simulado;
- migrar offline a nube;
- probar operaciones con más de 500 documentos afectados.

Registra para cada prueba:
- pasos;
- resultado esperado;
- resultado real;
- logs relevantes;
- estado PASS/FAIL/BLOCKED.

No marques como PASS una prueba que no pudo ejecutarse. No ocultes fallos
intermitentes. Compara los resultados con la línea base y reporta regresiones.
```

------------------------------------------------------------------------

## 6. Reglas para aceptar una corrección

Una corrección solo debe considerarse terminada cuando:

-   Existe una causa raíz identificada o una explicación basada en
    evidencia.
-   El cambio está limitado al problema.
-   Hay una prueba que falla antes de la corrección y pasa después,
    cuando sea viable.
-   Las pruebas existentes siguen pasando.
-   No se introdujeron secretos ni configuraciones privadas.
-   Se revisó la compatibilidad con datos ya guardados.
-   Los errores se comunican correctamente al usuario.
-   El agente entrega archivos modificados y resultados reproducibles.
-   El cambio está en una rama o commit identificable y no se ha
    mezclado sin autorización.

## 7. Límites de esta auditoría

Esta revisión no equivale a una prueba dinámica ni a una certificación
de calidad. No se ejecutó la aplicación, no se probó en dispositivos
físicos y no se verificó la configuración desplegada de Firebase.

Los resultados deben confirmarse en un entorno de pruebas. Las
referencias a límites de Firebase y Android deben contrastarse con la
documentación oficial vigente al implementar cada solución.

**Fin del informe.**
