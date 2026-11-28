# Golden Balloon V4.7.1 · PATCH22 (fuente)

## Correcciones

- El pie de configuración aparece como pendiente en cambios locales (HUD, controles, preferencias, colores, guardado rápido y trucos). El estado pendiente se conserva al cerrar y reabrir Ajustes; para contenido cambia la etiqueta a **Reiniciar y aplicar**. Las selecciones de HUD/intervalos comparan el valor actual aunque el usuario vuelva a la opción original.
- Al importar, activar, desactivar o retirar mods/texturas, el panel ya no reinicia automáticamente tras la confirmación: guarda/valida el cambio y deja visible **Reiniciar y aplicar** para que el usuario controle el reinicio. La retirada de pistas también queda pendiente de reconstrucción del catálogo.
- El botón Aplicar guarda también nombre visible, región, número de jugadores y URL de señalización escritos en la página P2P; antes, parte de estos campos se persistía principalmente al escanear salas.
- El reinicio abre el launcher inmediatamente; la pantalla de inicio espera en sondeos de 50 ms (máximo ~4 s) a que salga el proceso nativo antes de volver a validar e iniciar. Elimina la espera fija de 700 ms. La duración real sigue dependiendo de que Android y el motor terminen el proceso.
- `AppStorage` unifica rutas Java y nativas. Se pueden compilar variantes `internal` y `external` usando almacenamiento privado interno o directorio externo específico de la aplicación. Si el externo no está disponible/escribible, ambas capas usan el interno. No se solicita permiso de almacenamiento compartido.
- La identidad Android sigue en `org.goldenballoon.mobile`, el nombre visible sigue en `V4.7.1`, y el versionCode de prueba sube a `40722`. Para distribución real debe usarse la keystore original; no se incluye ni se inventa una firma de release.

## Dos compilaciones de almacenamiento

Requiere el SDK/NDK Android usados por `tools/android/build.py --sdk-only --install-sdk`.

- Interno: `bash tools/android/build_v47_storage_internal.sh` → `out/GoldenBalloon-Android-multiabi-storage-internal-debug.apk`.
- Externo app-specific: `bash tools/android/build_v47_storage_external.sh` → `out/GoldenBalloon-Android-multiabi-storage-external-debug.apk`.

Configura `GB_ANDROID_ABIS=arm64-v8a` para un APK de 64 bits o mantén el valor predeterminado para arm64 + ARMv7. Los nombres son distintos para que una compilación no sobrescriba la otra. Ambas usan el mismo `GB_SIGNALING_URL` por defecto para comparar almacenamiento manteniendo el endpoint de señalización constante. En un dispositivo, instalar una variante reemplaza la otra porque conservan el mismo applicationId; se recomienda probarlas en dos teléfonos/dispositivos separados. Cada perfil tiene sus propios ROMs, mods y partidas: importa una ROM autorizada y los mismos packs en cada variante.

## Límite de validación

El joystick ahora asigna la palanca al dedo que empieza dentro de su zona; los dedos que empezaron en los botones ya no pueden robar la palanca al pasar por esa zona. La vista táctil solo envía ejes y máscaras de botones; no elimina actores del juego. La desaparición del personaje necesita confirmación en un dispositivo con el juego.

La fuente y pruebas locales se revisaron, pero no se afirma que el APK se haya compilado ni que el P2P directo entre dos redes haya sido validado: no hay SDK/NDK Android configurado ni dos dispositivos disponibles. Las pruebas automatizadas del servicio de señalización no sustituyen una prueba de juego P2P UDP real detrás de NAT/CGNAT. Los informes de salida incluidos atribuyen varios cierres a `LOW_MEMORY` (PSS aproximadamente 293–434 MiB en esas muestras) y otros a `REMOVE TASK`; no contienen una traza fatal nativa que demuestre un fallo concreto del joystick.
