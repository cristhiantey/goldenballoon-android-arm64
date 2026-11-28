# Informe de auditoría — Golden Balloon V4.3 (fuente)

**Fecha:** 12 de octubre de 2026  
**Ámbito:** ZIP fuente V4.2 adjunto, APK V4.2 adjunto, código Android/CMake/SDL/native/online.  
**Tipo de auditoría:** revisión estática y verificaciones host posibles. No es una certificación de lanzamiento.

## 1. Material y arquitectura observada

El archivo fuente se extrajo y se inspeccionaron aproximadamente 2.473 entradas/archivos. El proyecto usa C/C++, CMake, SDL2, un motor nativo y una capa Android Java; el empaquetado Android lo hace `tools/android/build.py`/`tools/android/package_sdk.py` con herramientas del SDK, sin un build Gradle estándar en este árbol. El launcher se ejecuta en el proceso principal; `GameActivity` usa el proceso `:game` y `DeviceProbe` el proceso `:probe`. Esta separación explica por qué un error del renderer durante preflight puede no derribar el launcher, pero no garantiza que la inicialización real de la ROM no falle.

El APK V4.2 incluye `libmain.so`, SDL2 y libc++ compartida para `arm64-v8a` y `armeabi-v7a`. La presencia de esos ELFs no garantiza que todas las dependencias/símbolos, drivers o flujos funcionen en un dispositivo real.

## 2. Hallazgos y estado

| Área | Hallazgo | Estado en esta fuente | Validación pendiente |
|---|---|---|---|
| Gráficos Android | Preflight `gbprobe` y define Vulkan en la ruta Android | La lista de fuentes Android excluye `gfx_vulkan.c`, se elimina `libgbprobe.so` del empaquetado y el puente fuerza OpenGL ES | Compilar CMake/SDK y arrancar en GPU real |
| Perfiles | Selector separado de tier y renderer | Selector único Automático/OpenGL normal/Super Lite y migración de preferencias | Validar persistencia y GPU reales |
| Super Lite | Motor expone ajustes como escala interna/MSAA/FX | Se reducen ajustes existentes de forma conservadora | Perfil de frame pacing, visual quality y RAM por escena |
| Diagnóstico | Logs Java previos sin ciclo de informe integral suficiente | Añadido estado de sesión y reporte post mortem Java/etapa/memoria limitado | Señales nativas/tombstones exactos no son legibles por la app; tests de kill/segfault en dispositivo |
| Guardados | Selección/importación launcher no cubierta de forma uniforme y segura | Import ZIP con staging, límites, canonical paths, duplicados, backup/rollback; export manager común | Probar archivos reales de cada versión, restauración y compatibilidad del formato del juego |
| Personajes P2P | Hay mapa canónico ID/catálogo, pero el síntoma reportado no está reproducido en este entorno | No se introduce un cambio ciego de ID; no se declara corregido | Dos clientes, paquetes/IDs capturados, selección y comienzo de carrera |
| Pausa P2P | `online_race_pause.c` dice `LOCAL ONLY`; texto `THE RACE KEEPS GOING`; sim continúa por contrato anti-crash del rollback | **Pendiente bloqueante**; se preserva comportamiento heredado | Rediseñar pausa como estado de simulación acordado y probar replay/peer-drop |
| Movimiento WAN | Requiere distinguir paquetes antiguos, predicción y reconciliación | No se modificó netcode sin una reproducción/captura de estados | RTT/jitter/loss/reorder + dos pares reales |
| Bienvenida | Necesita idempotencia por versión | Guarda `shownVersionCode` cuando el diálogo se muestra | Prueba real de primera instalación y actualización |
| Firma | El APK entregado es Android Debug | Keystore de release no fue suministrado; no se crea otro para fingir continuidad | Comparar certificado autorizado y actualizar instalación real V4.2 |
| ARM32 | APK original contiene ELF ARM32 | El código de build incluye `armeabi-v7a`; no se compiló en este ambiente | Compilación nativa limpia, linker y ejecución real |

## 3. Seguridad y memoria

La importación rechaza entradas que excedan 512 entradas o 64 MiB descomprimidos, rutas absolutas/de unidad, componentes `.`/`..`, rutas repetidas y escapes del directorio temporal. Extrae en staging y conserva el directorio original como respaldo hasta la validación estructural final. Se añadió una prueba host que ejecuta la lógica real de import/export y simula los estados de recuperación preparados/confirmados. Esta validación inspecciona integridad de contenedor/árbol y archivos no vacíos; como no se identificó un único esquema de save data semántico en la importación, no debe afirmarse que puede reparar guardados corruptos a nivel interno del juego.

El registrador de diagnóstico limita el journal a 64 KiB y no intenta leer logcat privado/tombstones. Cuando no existe excepción Java, el informe indica que la causa es desconocida en lugar de inventarla. La memoria se registra cuando es accesible; no se impone el objetivo de 700 MiB sacrificando estabilidad.

## 4. Herramientas y limitaciones del entorno

En el entorno de trabajo no están instalados Android SDK/NDK, CMake Android, adb o Gradle. Se disponía de un JDK host y herramientas Python, insuficientes para probar el build Android completo. No hay dispositivos/emuladores anexos ni keystore de release autorizado. Los resultados reproducibles aparecen en `INFORME_PRUEBAS_V4_3.md`.

## 5. Dictamen

La fuente contiene cambios sustanciales y documentados en la ruta OpenGL Android, launcher, diagnóstico y gestión de guardados; no es una plantilla nueva. **No cumple aún los criterios de aceptación finales para declarar Golden Balloon V4.3 completo de producción**, porque la pausa P2P sincronizada, la estabilidad del netcode WAN, las pruebas reales ARM32/arranque/memoria y la firma de actualización siguen sin verificarse/resolverse.
