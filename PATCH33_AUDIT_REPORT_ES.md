# Informe de auditoría — PATCH33

## Fuentes revisadas

- `GoldenBalloon-V4.7.1-PATCH32-SOURCE.zip`: base completa de esta actualización.
- `GoldenBalloon-V4.6-SOURCE.zip`, V4.5, V4.4, V4.3 y fuentes previas disponibles: contraste de identidad Android, perfiles ROM, historial de soporte US 1.0/US 1.1 y evolución hasta PATCH29–PATCH32. La integración Legacy/XDelta objeto del cambio aparece en V4.7.1; los códigos anteriores no aportan un importador XDelta alternativo que sustituya esa ruta.
- `DKR-R-Version1.0.8`: referencia de importación Legacy. Se revisó `runtime-recomp/src/game/mods/legacy_mod_import.cpp`, `legacy_mod_format.cpp`, `legacy_mod_format.hpp` y las pruebas del importador. El patrón de referencia decodifica el VCDIFF contra bytes de ROM ya disponibles y valida/canonicaliza el resultado; no convierte una ausencia de metadatos del ZIP en una declaración automática US 1.1.
- `dkr-oot64-1.1(sixtyfour).zip`: contiene un único `.xdelta` (`DKR-OOT-64-1.1.xdelta`) y `DKR-OOT.txt`; no contiene `rom-base.json`. El texto habla de una actualización 1.1 del propio hack, pero no identifica US 1.0/US 1.1 como ROM de origen. El nombre del archivo y la versión del mod no son una huella de ROM base.
- Cuatro crash reports adjuntos de V4.4–V4.6: registran salidas Android en segundo plano por `LOW_MEMORY` o cierre solicitado, sin tombstone nativo y anteriores a esta ruta PATCH29/33. No aportan evidencia directa sobre este rechazo XDelta.

## Causa raíz confirmada

En `LegacyModManager.prepare()`, la ROM `game.rom` se valida primero y se identifica como `us.v77` o `us.v80`. Sin embargo, para un ZIP, el método `readBaseSpec()` devolvía `BUILD_US11` si no encontraba el manifiesto `rom-base.json`. La comparación siguiente rechazaba una ROM US 1.0 antes de llamar a `LegacyDelta.nativeApplyXdelta()`. Como el ZIP aportado carece de ese manifiesto, la ruta explica exactamente el mensaje que aparece en la captura.

El texto decía “declarado para US 1.1”, pero en este caso US 1.1 no estaba declarado por el paquete: era el fallback histórico de la app.

## Resultado del cambio

Ahora un ZIP sin manifiesto se asocia con la revisión obtenida de `game.rom` después de la validación nativa estricta y la verificación de huella. Un manifiesto explícito sigue siendo soberano y se contrasta contra esa ROM; un pin US 1.1 no se convierte en US 1.0 ni a la inversa. El decoder nativo continúa validando tanto la ROM fuente como la ROM de salida, por lo que no se acepta un parche para una base equivocada.

## Riesgo y pruebas pendientes

No se adjuntó una ROM limpia US 1.0/US 1.1 y `xdelta3` no está instalado como ejecutable en este entorno. Por tanto, no se pudo aplicar el parche real ni confirmar que su salida sea exactamente 12 MiB. Tampoco está configurado Android SDK/NDK para generar/ejecutar la APK. Se ejecutaron pruebas automáticas de fuente y de contratos; sus límites constan en `PATCH33_TEST_RESULTS.txt`.

**Conclusión:** se corrigió una incompatibilidad falsa demostrable en la selección de base para ZIPs sin `rom-base.json`. No se afirma que todos los parches de la comunidad sean compatibles; la compatibilidad final del paquete DKR-OOT debe confirmarse aplicándolo sobre una ROM US 1.0 limpia en Android.
