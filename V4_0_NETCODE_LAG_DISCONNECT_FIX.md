# Golden Balloon Android V4.0 — Netcode / FPS / Disconnect Fix

## Rendimiento Online
El Online ya no espera paquetes remotos dentro del tick de simulación. Usa la
predicción/repetición del último input que ya tiene MatchTransport y aplica las
correcciones tardías mediante dirty tick + rollback. De esta forma la latencia
de Internet no controla el FPS de render. La configuración gráfica/FPS sigue
siendo individual por teléfono.

## Desconexión segura
Si un jugador deja de responder durante la carrera, el host propone un tick de
takeover y lo transmite a los demás. Todos convierten ese mismo asiento a CPU
en el mismo tick. La carrera continúa; no se destruye la sesión por la salida
del otro jugador. Si se cae el host, primero se migra el host y luego el nuevo
host propone el takeover.

El mapeo endpoint -> canonical race slot queda congelado al empezar la carrera,
por lo que una salida no reordena los controles de quienes siguen conectados.

## Avisos
La app muestra un aviso cuando otro jugador pierde conexión o cuando la propia
conexión al relay se pierde y la sesión debe cerrarse de forma segura.

## Latencia y servidores
- TCP_NODELAY para paquetes pequeños.
- Pruebas de servidores en paralelo.
- El primer control+relay compatible se publica inmediatamente.
- La segunda muestra solo refina jitter y pérdida.

## Protocolo
Esta revisión usa GBV400003 y wire protocol v3 para no mezclar clientes V4
anteriores que no conocen el takeover de desconexión. Ambos teléfonos deben usar
esta misma revisión.

## Validación
- v4_online_client.c: compila con -Wall -Wextra -Werror en rama Android.
- test_v40_native_multiplayer.py: PASS.
- test_v40_aemu_transport.py: PASS.

La validación final de FPS y sincronización requiere dos teléfonos físicos.
