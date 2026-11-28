# Golden Balloon Android V4.0 — Online con lógica Local V3.2

## Cambio principal
El Online reutiliza la misma arquitectura nativa de V3.2 Local:
- un motor del juego por teléfono
- un único viewport/cámara local a pantalla completa por teléfono
- cada dispositivo controla solo su asiento canónico
- el relay transmite únicamente ticks de entrada y estado de sala
- no se transmite vídeo y no se usa split-screen remoto

`local_slot_mask == viewport_slot_mask == 1 << asiento_local` en cada teléfono.

## Inicio sincronizado
El host congela y transmite antes de arrancar:
- match epoch
- RNG seed
- pista
- orden canónico de jugadores
- personajes
- vehículos

Todos los teléfonos instalan el mismo SessionBridge + MatchTransport que usa el Local V3.2.

## Medición rápida de servidores
Los relays se miden en paralelo, no secuencialmente. Cada relay usa dos muestras rápidas del puerto de control y comprueba el puerto PDP. El selector conserva ping + jitter + pérdida para Smart Match.

## Capacidad
La sala puede mostrar hasta 6 miembros, pero la arquitectura jugable actual del motor conserva 4 slots humanos canónicos. No se falsea soporte de 6 corredores simultáneos.

## Validación realizada
- v4_online_client.c compila con -Wall -Wextra -Werror en harness de host.
- android_native_match.c pasa clang -fsyntax-only con las banderas del proyecto.
- menu.c pasa clang -fsyntax-only mediante test_v40_native_multiplayer.py.
- prueba AemuPostoffice control + PDP relay pasa.

La prueba final de latencia/render independiente requiere dos teléfonos reales.
