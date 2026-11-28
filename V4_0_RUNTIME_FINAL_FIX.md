# Golden Balloon Android V4.0 — Runtime Final Fix

## Menú original después de la carrera
Online vuelve a usar el post-race nativo:
- TRY AGAIN
- SELECT TRACK
- SELECT CHARACTER
- QUIT

TRY AGAIN conserva la sala y vuelve al lobby Online.
SELECT TRACK usa el selector original (host).
SELECT CHARACTER usa el selector original.
QUIT sale limpiamente.

## Desconexiones
El jitter/silencio normal ya no se trata como desconexión.
AemuPostoffice `DISCONNECT` es la señal autoritativa de caída de otro jugador.
Si ocurre durante la carrera, ese asiento pasa a CPU y los demás continúan.
Un reset temporal del socket propio conserva la sala e intenta reconectar al
mismo relay durante 30 segundos.

## Input
No hay delay artificial del control local:
- input_delay = 0
- lookahead local = 0
- loop Online ~2 ms durante carrera
- los remotos usan repeat-last prediction + rollback/correction

## MS
Durante la carrera aparece `ONLINE XX ms` con la fuente nativa:
verde <= 80, amarillo 81–160, rojo > 160.

## Inicio
Se reutiliza el fade/transición nativa antes de arrancar la carrera Online y se
muestra `INICIANDO CARRERA • XX ms`.

## Validación
- v4_online_client.c `-Wall -Wextra -Werror`: PASS
- test_v40_native_multiplayer.py: PASS
- test_v40_aemu_transport.py: PASS
- menu.c syntax: PASS
- game_ui.c syntax: PASS

La validación definitiva de FPS/reconexión requiere dos teléfonos físicos.
