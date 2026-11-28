# Golden Balloon V4.3 — cambios respecto a V4.2

## Cambios implementados en el código fuente

- La lista de fuentes de la compilación nativa Android excluye `gfx_vulkan.c`; deja de construir el preflight `libgbprobe.so` y no define `MDKR_VULKAN_BACKEND`. El puente nativo fuerza `MDKR_RENDERER=gl` y limpia `GB_VULKAN`. Las unidades de renderizado genéricas no exclusivas de Android permanecen para no romper otros destinos.
- El selector principal contiene Automático, OpenGL normal y Super Lite. Se migra el selector antiguo a la preferencia `graphicsProfile`; una preferencia renderer antigua no inicia Vulkan.
- Se implementa una ruta de diagnóstico Java limitada: UUID de sesión, PID, etapa, Android/ABI, resumen GPU, muestras de memoria, excepción Java no capturada, historial acotado y generación del informe durante el próximo arranque cuando la terminación anterior fue inesperada. Se intenta exportar con MediaStore a Descargas y se mantiene una copia local.
- Se añade selección de un ZIP de guardados desde el launcher. La importación extrae primero a staging, limita a 512 entradas y 64 MiB, valida rutas/duplicados y evita sustituir el guardado previo hasta después de comprobar la estructura extraída. Se conservan recuperación y respaldo ante fallos de publicación.
- El perfil Super Lite aplica escalado interno solicitado de 0,5×, desactiva MSAA y reduce ajustes gráficos que el código actual expone. Esto no demuestra que se alcancen 700 MiB en todos los juegos/dispositivos.
- Se añade bienvenida versionada con preferencia persistente y se elimina el selector de renderer antiguo del launcher. El apartado Mods no se expone en esta pantalla; el lector interno de contenido existente se conserva.
- El empaquetador establece `versionCode=40300`, `versionName=V4.3`, etiqueta de aplicación V4.3 y ya no empaqueta el preflight Vulkan.
- Se añade `tools/android/build_v43.sh`, prueba estática de contratos Android y documentos de compilación/auditoría/pruebas.

## Componentes que no deben anunciarse como arreglados todavía

- La pausa del P2P sigue siendo local y el vehículo continúa avanzando detrás de la superposición. Se dejó explícita la limitación en la bienvenida y los informes. No se implementó una coordinación determinista de pausa porque las rutas de rollback deben compartir el tick/estado y tienen un caso documentado de crash al reactivar la pausa retail; un cambio no probado puede romper la sesión.
- No se cambió la reconciliación de movimiento WAN ni se ha probado un arreglo del retroceso visual. Hace falta reproducirlo con logs de RTT, jitter, reordenamiento y pérdida, después ejecutar pruebas de red.
- Existe un mapa canónico de personajes en el árbol heredado, pero la asignación visual y las selecciones no se verificaron en dos clientes. No se declara como corregido solo por el mapa existente.
- No se midió el uso real de memoria (700 MiB), ni se probó el cierre/reinicio en el Redmi 9A o en otro dispositivo ARM32.
- No se compiló el APK V4.3 en este entorno ni se probó la actualización real desde una instalación V4.2 firmada en producción.

## Compatibilidad y firma

Se conserva el paquete `org.goldenballoon.mobile` y el builder permite las ABI `arm64-v8a` y `armeabi-v7a`. El APK de referencia V4.2 suministrado es debug-signed; la clave privada original de publicación no está en el material proporcionado. Por tanto, no puede certificarse una actualización sin desinstalar hasta conseguir y verificar el keystore autorizado.
