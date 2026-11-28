# Golden Balloon Android · HUD adaptable v5

Versión 1.8.2-adaptive-hud-experimental, versionCode 5.

- Adaptación automática activada por defecto: la vista 3D sigue la relación de la superficie disponible y el área segura de menús conserva 4:3. Los formatos extremos conservan las bandas necesarias dentro de los límites del motor.
- Se impide la ruta antigua de estiramiento en Android, incluso si está en preferencias antiguas. El ajuste se realiza en la política de cámara/renderer, sin escalar una captura de la imagen.
- En Pantalla se puede desactivar el ajuste automático para usar un formato fijo con bandas; el formato manual no estira la imagen.
- Engranaje dibujado con líneas vectoriales, fondo casi transparente y área táctil de 48 dp. Conserva la confirmación del editor HUD con un icono de marca.
- FPS pequeños y legibles con cifras tabulares, fondo tenue y sombra suave, actualizados como máximo una vez por segundo mientras son visibles.
- Sustitución del gran cartel de mando por un pequeño icono sin fondo. En Controles: automático (se oculta a los 3 segundos), fijo u oculto. No tapa una franja del juego ni intercepta controles.
- Las posiciones de los elementos superpuestos respetan los recortes y barras de Android y se recalculan al cambiar el tamaño disponible. No se redimensiona arbitrariamente la superficie SDL.
- Sin bitmaps decorativos, desenfoque continuo ni bucles de animación para estos elementos. El impacto de rendimiento no se ha medido en teléfono.
- Se mantienen el tema naranja, los créditos de Cristhiantey, las opciones y el soporte de vibración solo en mandos de v4.

## Verificado

Compilación real de ARM64 y ARMv7, compilación Java, firma y estructura APK, alineación ARM64 de 16 KiB. Prueba tests/test_android_display_fit.c compilada con __ANDROID__: adaptación a cinco tamaños, región 4:3 contenida, formato fijo sin deformación, invalidación de la caché al cambiar de modo y neutralización de preferencias antiguas de estiramiento.

No probado visualmente en un teléfono Android. El comportamiento final en el dispositivo y el impacto de rendimiento necesitan prueba real. Sin ROM ni recursos de juego incluidos. Port experimental no oficial basado en Golden Balloon y la decompilación comunitaria; conserva sus licencias y créditos.
