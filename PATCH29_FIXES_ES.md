# Golden Balloon V4.7.1 PATCH29 — cambios aplicados

- Se conserva la corrección de PATCH28 para `ASSET_MISC_MAGIC_CODES`: `VERSION_us_v77` usa dos offsets por entrada y v80 conserva tres.
- Los archivos `.xdelta` sueltos toman la base de `game.rom` solo después de validar estructura, tamaño y huella de la ROM importada. El decodificador nativo vuelve a comprobar la revisión de entrada y de salida.
- Los ZIP con `rom-base.json` continúan fijados a una revisión; los ZIP antiguos sin manifiesto conservan US 1.1 como base predeterminada. Para declarar US 1.0 dentro de un ZIP se exige su manifiesto/fingerprint.
- La capacidad de salida XDelta baja de 64 MiB a `DKR_ROM_SIZE_BYTES` (12 MiB), que coincide con el tamaño admitido por este cargador. No se cambia el límite separado de 64 MiB de la ventana XDelta.
- La exportación de registros ahora incluye también `crash-exception-latest.txt`, que antes se generaba pero no se adjuntaba al ZIP de diagnóstico. Al abrir el launcher se vuelve a identificar en segundo plano la ROM guardada por su huella, para que una US 1.0 ya importada aparezca en verde antes de iniciar el juego. El indicador del launcher y de inicio muestra verde a una revisión compatible y verificada; diferencia US 1.0, US 1.1 y Europa. Los mods se describen como compatibles cuando declaran la revisión correcta; no se promete que cualquier mod sea universal.
- Se avanza `versionCode` a `40729`, manteniendo `versionName=V4.7.1`, el paquete `org.goldenballoon.mobile` y el mecanismo de firma externo a la fuente.

## Limitación del crasheo informado

Los reportes adjuntos disponibles son de V4.4–V4.6, y ninguno contiene un tombstone nativo que identifique el cierre posterior a la animación de la ROM US 1.0 actual. PATCH28 resuelve el defecto confirmado de layout de magic codes, pero no debe declararse que soluciona una caída distinta en gameplay sin un registro de esa sesión. Se conserva la instrumentación existente; el cierre tardío queda pendiente de confirmación en un dispositivo con `session.log`/`crash-exception-latest.txt` o tombstone nuevo.
