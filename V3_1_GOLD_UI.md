# Golden Balloon V3.1.1 — Gold UI (revisión 8)

Parche sobre V3.1. No cambia la lógica del juego ni elimina opciones.

## Interfaz

- Launcher inspirado en el prototipo: fondo carbón, logo vectorial dorado, engranaje arriba, botón principal con degradado, selectores de perfil/motor, importación y actualizaciones, información del sistema plegable y herramientas.
- Relieve mediante degradados y elevación de vistas Android. No se ejecuta una escena 3D adicional ni animaciones continuas para decorar la interfaz.
- Ajustes dentro del juego: se mantienen Pantalla, Controles, Sonido, General y Update. Cada apartado dentro de estas pestañas empieza cerrado y se despliega por su nombre. Se conservan los controles, campos, perfiles, colores y botones existentes.
- Barra de arranque compartida por launcher y juego. Avanza al recibir eventos reales; los tramos no representan una estimación de tiempo. Solo el contador de inicio automático usa un temporizador.

## Inicio automático

En el engranaje del launcher, activar «Iniciar el juego al abrir el launcher» y pulsar Guardar. Viene desactivado. Requiere ROM importada, ofrece tres segundos para cancelar y pasa por el mismo diagnóstico que el inicio manual. No se repite al volver desde el juego o desde otra pantalla. Se pausa si el último arranque no llegó a la primera presentación. No garantiza detectar todos los fallos posteriores a esa primera presentación.

## Diagnóstico real

- Consulta ABI, memoria disponible/total y condición lowMemory de Android.
- Crea contexto EGL ES 3.2, 3.1 o 3.0 y prueba framebuffer RGBA8.
- Compila y enlaza shaders, dibuja un triángulo verde sobre un framebuffer previamente rojo y lee el píxel. No usa el nombre de la GPU como sustituto de esa comprobación.
- Exporta `probe-report.txt` junto a los registros y `boot-state.json`; conserva la última etapa si el proceso de diagnóstico falla.
- Omite Vulkan si no está empaquetado ANGLE, se elige GLES o se solicita perfil mínimo. Esta APK continúa usando GLES/Fast3D; no añade un renderer Vulkan operativo.
- Memoria baja selecciona un perfil más conservador. El perfil ligero/mínimo evita el desenfoque del menú.
- Un fallo de presentación informado por SDL/EGL no incrementa el contador de imágenes presentadas que completa el arranque.
- Se mantienen los procesos separados `:probe` y `:game`, sin manejadores de señales que interfieran con debuggerd.

Una comprobación pequeña de 8×8 no demuestra que toda la carga del juego funcione. No se dispone de un PowerVR GE8320 físico; no se garantiza ausencia de cierres ni se determina la causa exacta del caso reportado sin sus registros.

## Compilar

```sh
python3 tools/android/build.py --sdk-only --install-sdk --abis arm64-v8a,armeabi-v7a --jobs 2
```

Android 8/API 26 o posterior, GLES 3.0+. `versionCode=8`; versión visible V3.1.1 Gold UI. Update conserva la base semver 0.3.1 y detecta releases con versión numérica superior. Para publicar actualizaciones instalables sobre una versión existente, usar su clave original mediante las variables GB_SIGNING_* del empaquetador. La APK de prueba usa firma debug de este entorno; no se incluye la clave privada.

## Si vuelve a fallar

Primero prueba «Reintentar con perfil mínimo» y «Compartir registros» en el launcher. Para incluir un fallo nativo completo, conecta ADB, ejecuta:

```sh
adb logcat -c
adb logcat -b all -v threadtime > goldenballoon-logcat.txt
```

Pulsa Iniciar juego, espera el fallo y detén el comando con Ctrl+C. Adjunta el ZIP exportado y `goldenballoon-logcat.txt`, modelo, versión Android y perfil elegido. Para simbolizar usa el ZIP de símbolos de ESTA compilación y `ndk-stack -sym <carpeta-de-la-ABI> -dump goldenballoon-logcat.txt`.
