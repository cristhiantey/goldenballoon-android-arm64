# Golden Balloon Android V4.0 — auditoría de pantalla negra en multijugador nativo

## Resultado

Se localizaron y corrigieron cuatro rutas capaces de dejar la presentación en negro o aparentar un bloqueo durante el arranque del multijugador nativo.

### 1. Entrada local J1/J2 detrás de un fade negro

Antes, `JUGAR CON J2` iniciaba `sMenuTransitionFadeIn` y después el engine thread podía esperar hasta 45 s dentro de `mdkr_android_native_match_begin_selection()`. Si el peer o el callback Java tardaban, el último frame visible podía ser el `FADE_STAY` negro.

Corrección:

- La barrera J1/J2 se completa mientras el título todavía está visible.
- El timeout queda limitado a 12 s.
- `NativeRoom` ahora tiene un `startMenuPump()` independiente del temporizador de telemetría/UI, por lo que `BEGIN`, `GO` y `RACE` siguen avanzando aunque el callback de FPS/UI se retrase.

### 2. Preparación local de carrera detenía el render

`mode_menu()` hacía `return` inmediato mientras `mdkr_android_native_match_race_pending()` era verdadero. La transición del selector de pista seguía avanzando globalmente y podía quedar en negro mientras ambos motores se preparaban.

Corrección:

- Se cancela el velo opaco con `transition_end()`.
- Se presenta un frame explícito `SINCRONIZANDO J1 / J2 / PREPARANDO AMBOS MOTORES...` mientras se espera el commit de la carrera.
- La simulación de carrera todavía no avanza antes del commit; solo se conserva una presentación visible.

### 3. Online podía oscurecer antes de recibir el roster de lanzamiento

El lobby reaccionaba a `race_started` iniciando el fade negro antes de comprobar `launch_slot_count`. Como el snapshot de red puede publicar `race_started` una actualización antes que el roster inmutable, un roster retrasado o incompleto podía dejar el `FADE_STAY` negro indefinidamente.

Corrección:

- El fade de salida solo empieza cuando `launch_slot_count` está entre 2 y el máximo de jugadores humanos soportado.
- Mientras el descriptor está incompleto, el lobby sigue visible y muestra `SINCRONIZANDO DATOS DE CARRERA`.
- Si el roster se invalida después de haber empezado un fade, el fade se cancela y se vuelve a revelar el lobby.

### 4. Señal de launch consumida sin descriptor

Una desconexión podía retirar el roster entre `take_race_launch()` y `mdkr_net_roster_runtime_launch_descriptor()`. El token quedaba consumido y una transición `FADE_STAY` podía permanecer negra.

Corrección:

- Si el descriptor es NULL, se ejecuta `transition_end()` inmediatamente.
- Online vuelve al lobby y finaliza el intento de carrera.
- Local vuelve al frontend/título en vez de permanecer bajo el blackout.

## Protección que ya estaba correcta

`game/src/online/online_race_boot.c` ya libera correctamente el blackout después de que el nivel se instala:

- `transition_end()`
- `enable_new_screen_transitions()`
- transición reveal desde negro

Esa ruta se mantiene.

## Validación

Pasaron:

- `tools/android/test_v40_aemu_transport.py`
- `tools/android/test_v40_native_multiplayer.py`
- `tools/android/test_v32_local_multiplayer.py` (actualizado al backend `NativeRoom` actual)
- `tools/android/test_v40_fullscreen_surface.py`
- sintaxis de `game/src/thread3_main.c` con la superficie Android stub necesaria para la comprobación host

## Límite de la validación

La auditoría demuestra las rutas de estado y elimina los blackouts lógicos encontrados. La validación final todavía debe hacerse en dos teléfonos físicos, especialmente con Wi-Fi Direct y Bluetooth, porque latencia del framework Android, drivers y ciclo de vida de Activity no pueden reproducirse completamente con las pruebas estáticas/host.
