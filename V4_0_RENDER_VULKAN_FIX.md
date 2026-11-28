# Golden Balloon Android V4.0 — renderizado y Vulkan nativo

Se trabajó sobre los fuentes adjuntos, conservando el juego, el HUD, los ajustes y los transportes online y local. Esta compilación es de prueba (versionCode 40006), para ARM64 y ARMv7. No incluye ROM ni recursos extraídos del juego.

## Actualización de compatibilidad — 40006

La captura identifica un Infinix X6525 con UMS9230/T606 y Android 13. No se recibió un logcat del cierre ni se conectó ese teléfono: no se atribuye su fallo a una instrucción concreta del controlador ni se declara reparado en hardware real.

### OpenGL ES revisado primero

- El diagnóstico solicita primero ES 3.0, realiza compilación/enlace GLSL ES300, dibuja en un framebuffer RGBA8 de 256×256 con profundidad de 16 bits y verifica el píxel leído. Guarda la combinación EGL que funcionó y el límite de textura. Una medida de 64 dibujos sincronizados aporta una señal sintética conservadora, no un benchmark del juego.
- El proceso del juego recibe esa combinación y la prueba primero. Los fallos de creación de ventana/contexto siguen destruyendo sus recursos antes de probar otra configuración. No se acepta un contexto ES2.
- Si el framebuffer de escena rechaza la textura de profundidad de 24 bits, se intenta profundidad de 16 bits antes de abandonar ese framebuffer. Se conservan los límites existentes de textura/renderbuffer y el MSAA desactivado en perfiles automáticos de arranque.

### Vulkan revisado y reforzado

- La prueba anterior solo enumeraba una cola gráfica. Ahora crea un dispositivo, carga los shaders SPIR-V del renderer retail y crea su pipeline; ejecuta un renderpass RGBA8 con borrado verde, copia la imagen a memoria y valida el píxel tras una fence. Es una prueba real de comandos y compilación del pipeline; el diagnóstico no dibuja una escena del juego ni valida la presentación en la pantalla del teléfono.
- El sondeo vive en `:probe`: un cierre o una espera agotada durante la prueba Vulkan bloquea Vulkan para esa huella de sistema y vuelve a ejecutar el diagnóstico GLES desde el launcher. Un resultado negativo también selecciona GLES.
- Se cargan las funciones de dispositivo mediante `vkGetDeviceProcAddr` después de crear el dispositivo. La memoria visible a CPU ya no tiene que ser necesariamente coherente: se vacían explícitamente los buffers cuando corresponde.
- Las fences de frame y de carga de texturas tienen un límite de cinco segundos. Ante una espera agotada en Android se termina el proceso aislado del juego, evitando liberar recursos que aún pueda estar usando la GPU. El siguiente arranque utiliza GLES. Una llamada interna del propio driver que se bloquee no queda convertida mágicamente en una llamada cancelable.
- Un registro por sesión permite bloquear Vulkan si el proceso desaparece en primer plano sin cierre normal, también después de presentar su primera imagen. Esto es una recuperación conservadora: Android podría haber terminado el proceso por una causa diferente al driver. Las terminaciones normales y las sesiones en segundo plano no se clasifican así.
- El bloqueo se conserva entre reinicios y se invalida al cambiar la huella del sistema. El botón «Reevaluar Vulkan después de actualizar el sistema» permite repetir explícitamente el diagnóstico. Los registros exportados incluyen el estado de sesión y el motivo del bloqueo.

### Perfil automático y pantalla

Se activa al seleccionar «Rendimiento · Automático», que es el perfil predeterminado. El motor automático sigue prefiriendo GLES por su cobertura de funciones. Vulkan sigue siendo una elección experimental explícita.

La política combina RAM total/disponible, señal low-RAM de Android, ABI, CPUs disponibles, frecuencia máxima si sysfs permite leerla, identidad del hardware, resultado GLES y coste sintético de dibujo. Si no se puede leer la frecuencia del CPU se usa un techo conservador; no se rechaza el dispositivo. UMS9230/T606, PowerVR, poca memoria o proceso de 32 bits reciben un perfil ligero. No se deduce la GPU del nombre comercial del teléfono.

El límite inicial es 30 FPS en perfiles ligeros/mínimos, hasta 60 en el estándar y hasta 144 solo cuando RAM, CPU y prueba sintética cumplen los criterios conservadores. El valor concreto se calcula con la frecuencia **activa** de la pantalla y un divisor de ella; nunca se aplica 120 FPS solo porque el panel anuncia algún modo de 120 Hz. Ejemplos: un techo de 60 en pantalla de 90 Hz produce 45 FPS; un techo de 30 en 120 Hz produce 30 FPS. Los límites enteros se redondean y no prometen sincronía perfecta en paneles con frecuencias fraccionarias.

En Android 11 o posterior se solicita la tasa mediante `Surface.setFrameRate` cuando cambia el objetivo. Es una solicitud al sistema, que puede mantener otra frecuencia por batería, temperatura o política del fabricante. Se vuelve a leer la tasa activa durante la partida. En Android 8–10 el motor limita la presentación con el modo activo, sin esa API de solicitud.

El ahorro de batería y el estado térmico moderado o superior bajan el techo a 30 FPS. Tras ocho muestras de rendimiento claramente inferiores al objetivo, fuera de menús/edición y después del arranque, se reduce el objetivo; si ya está en 30 FPS se baja la escala interna. Esto adapta hacia abajo de forma conservadora y no persigue automáticamente máximos que puedan causar oscilaciones.

La escala GLES se calcula con un presupuesto de píxeles y un máximo de 1×/0,75×/0,5× según el perfil. Conserva el tamaño físico del SurfaceView y el aspecto del viewport. El ajuste automático fuerza el encuadre correcto del frontend, incluido el tratamiento proporcional de sprites y HUD, y actualiza el presupuesto al cambiar el tamaño. Los perfiles manuales ligero/mínimo siguen conservando sus límites fijos. Los ajustes automáticos son de ejecución, no una edición permanente del archivo de configuración del usuario.

Los FPS altos utilizan interpolación del frontend; el reloj de simulación original y el protocolo online no se aceleran. Un dispositivo puede seguir sin alcanzar el objetivo por la carga de una pista o por restricciones del sistema.

### Pruebas de esta actualización

- Compilación C/C++ y Java, firma y empaquetado de ambas arquitecturas; APK V4.0, versionCode 40006. Verificación de alineación de 16 KiB en ARM64.
- `TestDevicePolicy.java`: T606, poca memoria, frecuencia CPU desconocida, techos conservadores/altos, divisores de 60/90/120/144 Hz, presupuesto proporcional y rotación.
- `test_vulkan_preflight.c`: shaders/pipeline de producción, renderpass y lectura real; validación Khronos sin errores en el resultado final.
- `test_vulkan_native.c`: colores y dos texturas reales, resize, vida de texturas y vaciado explícito de memoria; validación Khronos sin errores en el resultado final. Se utilizó llvmpipe, no una GPU del Infinix.
- `test_v3_egl_fallback.py`: diagnóstico seleccionado, fallos inyectados de ventana/contexto, rechazo ES2, limpieza y alternativa GLES.
- 14 pares de shaders GLES compilados/enlazados en Mesa ES3; checks de configuración, controles y relay; integración online y transporte AemuPostoffice.
- Pruebas de ajuste de pantalla en cinco tamaños, escala interna y retirada del negro del lobby: pasaron.

No se ejecutó el APK en teléfonos reales ni una carrera con ROM o dos teléfonos. Los caminos que requieren un driver Android específico, pérdidas reales de dispositivo, cambio térmico o muerte de proceso necesitan validación física. Compatibilidad universal no es verificable ni una propiedad de esta implementación: su mínimo sigue siendo Android 8/API26 y GLES3.0. Vulkan sigue sin las funciones avanzadas de GLES enumeradas más abajo; su escala sigue mapeando al framebuffer físico y no ahorra píxeles de fragmento mediante un framebuffer interno independiente.

Para probar en el teléfono reportado: instalar esta compilación, seleccionar «Rendimiento · Automático» y «Motor · Automático (OpenGL ES)», iniciar y comprobar el contador de FPS, proporciones, ida/vuelta de segundo plano y entrada a carrera online. Para investigar un fallo residual, exportar registros del launcher; para un crash nativo, añadir logcat/debuggerd del dispositivo. No se incluye ROM.

Esta actualización conserva la firma de la compilación de prueba anterior: puede instalarse encima de **ese APK generado**. Sigue teniendo una firma distinta del APK original adjunto; para actualizar el original sin desinstalar hay que recompilar con su clave de firma.

Referencias técnicas: [funciones de dispositivo Vulkan](https://docs.vulkan.org/refpages/latest/refpages/source/vkGetDeviceProcAddr.html), [frecuencia de pantalla Android](https://developer.android.com/games/optimize/display-refresh-rate-change), [solicitud Surface.setFrameRate](https://developer.android.com/media/optimize/performance/frame-rate).

## Auditoría y origen

Se descargó y revisó el código original de https://github.com/akratch/goldenballoon, commit `106bad37244a2f8829bab21c655d25ff4b4dcdbf`. Golden Balloon es un port nativo basado en la decompilación de Diddy Kong Racing. No se sustituyó el proyecto Android por el upstream: se compararon los puntos de arranque, la interfaz del renderizador y las transiciones.

El APK adjunto incluye ambas arquitecturas y usa SDL2. El ZIP Android fuerza OpenGL ES; su código Vulkan anterior solo sondea la disponibilidad del dispositivo y prueba ANGLE si se incorporan bibliotecas aparte. El APK adjunto no contiene esas bibliotecas ANGLE. Un sondeo de Vulkan no equivalía a tener un backend nativo.

El ZIP adjunto, además, tenía siete errores de compilación Java: faltaba importar AlertDialog y el guardado del HUD llamaba a sobrecargas numéricas de JSONArray que requieren gestionar JSONException. Se corrigieron sin quitar el editor de controles.

## Pantalla negra online

El lobby ejecutaba `sMenuTransitionFadeIn`, que termina en negro y permanece con `FADE_STAY`. La ruta de carrera directa no reemplazaba ese efecto. Eso permite que una carrera ya cargada siga dibujándose detrás de un rectángulo negro.

La ruta Android ahora carga la pista y después retira el efecto del lobby e inicia una transición de revelado de 20 ticks que termina. También recupera el lobby cuando se rechaza la preparación de la sesión, tanto en la validación inicial como en la instalación asíncrona del roster y de las entradas. Un fallo de preparación ya no debe dejar una transición negra permanente.

Esto corrige una causa demostrable en el código; no prueba que sea la única causa de todos los reportes. No se ejecutó una partida real con dos teléfonos ni una ROM durante esta revisión.

## Imagen pequeña y perfiles

Se eliminó `SurfaceHolder.setFixedSize` del arranque. Cambiar el tamaño físico del buffer a 640/960 píxeles después de crear SDL podía separar el tamaño de la superficie del tamaño que conocía el motor. Ahora la superficie sigue el tamaño de su vista y el frontend conserva la separación entre resolución de salida y resolución interna.

OpenGL ES permite escala interna 0,5× y 0,75× en Android. Los perfiles mínimo y ligero utilizan esas escalas; el perfil PowerVR ya no las sobrescribe con 1×. El reescalado ocurre dentro del motor y llena la misma pantalla. Se mantienen la adaptación automática y las proporciones originales, sin estirar el contenido.

## Backend Vulkan directo

Nuevo `platform/fast3d/gfx_vulkan.c`, integrado en `GfxRenderingAPI`, CMake, SDL y el selector del launcher. Usa Vulkan 1.0 mediante el cargador de SDL, sin ANGLE, EGL, OpenGL ES ni WebGPU para sus dibujos. No enlaza obligatoriamente libvulkan.so: los equipos sin Vulkan pueden usar GLES.

Implementa instancia, dispositivo, cola gráfica con presentación, superficie, swapchain, imágenes de profundidad, buffers, carga de texturas, samplers, descriptor sets, pipelines, shaders SPIR-V, combinador de uno/dos ciclos, niebla, corte de alfa, filtrado de tres puntos, atributos afines, viewport, scissor y presentación. El pool de vértices tiene un límite de 32 MiB por frame. Una fence protege los recursos de cada frame; los semáforos de presentación pertenecen a las imágenes del swapchain. Las texturas que se reemplazan o eliminan se retiran después del trabajo pendiente. Se recrea el swapchain ante cambios de tamaño y estados out-of-date/suboptimal.

Los SPIR-V están incluidos: compilar el APK no requiere instalar un compilador de shaders. `tools/android/build_vulkan_shaders.py` permite regenerarlos si se modifica el GLSL.

El launcher ofrece Automático (GLES), OpenGL ES 3.x y Vulkan nativo experimental. Si no se puede crear la ventana o inicializar Vulkan, se destruyen sus recursos antes de intentar una ventana y un contexto GLES nuevos. La alternativa GLES utiliza primero la versión y la profundidad que pasaron el diagnóstico aislado; por defecto solicita GLES 3.0 y profundidad de 16 bits, y prueba otras combinaciones si falla. No se añadieron motores ajenos al juego ni un backend ES2 incompleto.

### Límites de esta primera implementación

Vulkan es nativo directo, pero experimental; no tiene paridad total con el backend GLES. Presenta a resolución física y mapea las coordenadas internas a la salida: no realiza el supersampling/downsampling en un framebuffer independiente. Tampoco implementa todavía MSAA, sombras remasterizadas, SSAO, captura/readback, mezclas de memoria RDP exactas ni dibujo de meshes modernos/skinning personalizados. Las opciones avanzadas del renderizador existente se conservan para GLES. El juego retail usa el frontend compartido de triángulos y texturas.

No se comprobó la fidelidad de todas las pistas, HUDs, efectos o cámaras con una ROM, ni el rendimiento real de Mali/MediaTek, Adreno o PowerVR. La etiqueta experimental y el inicio automático con GLES son deliberados. No se promete compatibilidad universal ni que todos los efectos avanzados ya estén portados a Vulkan.

## Verificación realizada

- Compilación nativa y Java completa para arm64-v8a y armeabi-v7a; empaquetado y firmas APK v2/v3 verificados.
- Comprobación ELF/ZIP: ARM64 con LOAD de 16 KiB; ARMv7 con comprobación ELF32 correspondiente.
- `test_android_online_reveal.c`: ejecuta el código de boot real con dependencias de carga instrumentadas; confirma el orden carga de pista → retirada del efecto → revelado finito.
- `test_android_display_fit.c`: adaptación y región segura 4:3 en cinco tamaños, incluidas orientaciones distintas.
- `test_android_render_scale.c`: escalas internas 0,5×/0,75× sin cambiar salida.
- `test_vulkan_native.c`: dibujo real con Vulkan/llvmpipe y lectura de píxeles de la ventana X11; comprueba color, ambos canales de textura, coordenadas internas reducidas llenando salida, recreación de swapchain, actualización/eliminación diferida de texturas y teardown. Pasó con la capa Khronos de validación habilitada, sin errores de validación en el log.
- GLES: 14 pares de shaders del generador existente compilados y enlazados en Mesa ES3.
- Checks de configuración, volumen, mando, salida Android, shader afín, catálogo Java/C y siete pruebas del relay local: pasaron. Se actualizó una expectativa antigua del test de entradas: el puerto canónico cero es válido para online; el puerto cuatro sigue siendo inválido.
- Checks V4 de integración del menú online y smoke test del transporte AemuPostoffice: pasaron. Estos checks no sustituyen una carrera por Internet.

## Compilar

```sh
GB_VERSION_CODE=40006 python3 tools/android/build.py --sdk-only --install-sdk --abis arm64-v8a,armeabi-v7a --jobs 4
```

El ZIP incluye los fuentes del juego/port y los archivos de dependencias fijados por SHA-256 (SDL2, HarfBuzz y SheenBidi). No incluye SDK/NDK, carpetas de compilación, ROM, claves de firma ni el APK dentro del ZIP. Se requieren el SDK/NDK fijados por el script y Java.

## Instalación y test

Este APK tiene una firma de prueba distinta de la del APK adjunto. Android no permite instalarlo encima conservando el paquete con otra firma. Exporta tus guardados con la aplicación actual antes de desinstalarla. Para distribuir una actualización instalable encima, recompila con tu clave original mediante GB_SIGNING_KEYSTORE y las variables de firma del empaquetador.

En ambos teléfonos usa esta misma compilación. Primero prueba con Automático/GLES: arranque en perfil normal y mínimo, abrir ajustes, cambiar pantalla completa y volver desde segundo plano. Después prueba crear/unirse a sala, iniciar carrera, cámara de cada jugador y otra carrera. Repite con Vulkan nativo experimental. Si falla, conserva `session.log`, modelo del teléfono, ABI, GPU y Android; una pantalla negra aislada no identifica un error de red o un fallo de shader.

## Auditoría V3.0 → V3.1.1 → V4.0: pantalla pequeña

Se comparó la fuente asociada al APK base V3.0 (`SHA-256 b8d9a8bcf077e79b1e7b1d7da7edb7d441ee55d40c2269e3f6226252e9daad37`) con V3.1.1. V3.0 dejaba que SDL/Android mantuvieran el `SurfaceView` al tamaño completo del layout. V3.1.1 introdujo `SurfaceHolder.setFixedSize()` con topes de 960/640 píxeles para perfiles de compatibilidad. Ese cambio podía desacoplar el tamaño físico del buffer del tamaño de la vista y presentar la carrera como una imagen pequeña en algunos dispositivos.

V4.0 conserva explícitamente la política de V3.0: nunca reduce el `SurfaceView`. `restoreSurfaceLayoutSize()` llama `setSizeFromLayout()` al crear/reanudar la actividad, tras cambios de configuración, al recuperar foco y después de cambios de pantalla completa. Los perfiles automático/ligero/mínimo reducen únicamente `Video.RenderScale` dentro del motor; la salida SDL continúa ocupando el layout completo. El cálculo automático usa primero las dimensiones del contenedor Android para no realimentarse desde un buffer de tamaño anómalo.

`tools/android/test_v40_fullscreen_surface.py` bloquea la reintroducción de `setFixedSize()` y verifica que continúen presentes la restauración al tamaño del layout, el comportamiento de pantalla completa de V3.0 y la ruta de escala interna.
