# Golden Balloon Android · Naranja v4

Port Android por Cristhiantey, basado en Golden Balloon y la decompilación comunitaria. Se conserva la lógica original del juego, las licencias y los créditos originales. Adaptado con ayuda de inteligencia artificial; experimental y no oficial. No afiliado con Nintendo, Rare ni Microsoft. Sin ROM ni recursos extraídos.

## Interfaz
- Ventana oscura con bordes redondeados y acento naranja, inspirada en Windows 11.
- Pestañas Pantalla, Controles, Sonido y General; cada una conserva su desplazamiento y los valores pendientes al cambiar de pestaña.
- Tarjetas por sección y ajustes del motor ordenados por nombre en español.
- Acciones Aplicar y Aplicar y volver en una fila independiente del contenido desplazable.
- Créditos al final de General: TikTok @cristhiantey y https://youtube.com/@cristhiantey.
- Migración inicial a la paleta naranja. Se conserva la personalización posterior.

## Mandos y vibración
- Se elimina la vibración del teléfono, incluida la respuesta de los botones táctiles. Las preferencias antiguas no la reactivan.
- SDL sigue manejando los mandos. Su driver Android ahora consulta y activa el vibrador del InputDevice correspondiente; no se asignan mandos por orden de enumeración.
- Usa VibratorManager del mando desde Android 12 y el vibrador de InputDevice en versiones anteriores. Conserva los perfiles de intensidad cuando el dispositivo permite controlar amplitud.
- Cancelación al abrir el menú, pasar a segundo plano, perder foco o cambiar dispositivos. La parada nativa cubre también mandos gestionados por SDL HID.
- Botón para enviar un pulso de prueba de 250 ms. Sin soporte expuesto por Android, se indica la limitación y no se activa el teléfono.
- La preparación aplica de forma idempotente el adaptador de SDL de tools/android/sdl_controller_patch.py al archivo oficial cuya descarga conserva su hash original.

## Compatibilidad
- APK combinado arm64-v8a y armeabi-v7a, Android 8/API 26 como mínimo.
- Shaders GLSL ES 3.00 y cabeceras GLES 3.0. Creación de contexto con intentos ES 3.2, 3.1 y 3.0. Manifest y lanzador permiten ES 3.0.
- Se elimina para GLES la consulta de diagnóstico de textura que requería ES 3.1. La comprobación de errores de subida permanece activa.
- Se integra en CMake la equivalencia bcmp=memcmp para ARMv7, usada en comparaciones de igualdad, de modo que la compilación sea reproducible sin una opción manual en la caché.
- Perfil ligero: 30 FPS, escala 1, MSAA y sombras desactivados. Respeta la elección de interpolación.
- No se promete compatibilidad con todos los controladores o mandos. No añade Vulkan ni soporte ARMv5/ARMv6.

## Verificación realizada
- Compilación real C/C++ y Java de ambas arquitecturas con NDK 28.2.13676358 y API 35.
- Firma debug comprobada, zipalign y verificador estructural del APK aprobados; LOAD de ARM64 alineados a 16 KiB.
- Prueba nativa android_output: teléfono sin vibración incluso con la preferencia antigua activada, además de audio y entradas remotas.
- Prueba de conversión de interpolación afín GLES aprobada.
- 14 pares de shaders generados por el renderer real compilados y enlazados en Mesa, restringido a OpenGL ES 3.0 (tests/check_android_gles_driver.py).
- No ejecutado en teléfono ni emulador Android: apariencia final, una carrera, controlador Mali y vibración física pendientes de prueba en dispositivo.

## Compilar

    python3 tools/android/build.py --sdk-only --install-sdk --abis arm64-v8a,armeabi-v7a --jobs 2

Salida: out/GoldenBalloon-Android-multiabi-debug.apk. El código de versión del APK es 4 y versionName es 1.8.1-orange-multiabi-experimental.
