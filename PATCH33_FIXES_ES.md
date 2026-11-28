# Golden Balloon V4.7.1 — PATCH33

## Problema reproducido en la fuente

El ZIP `dkr-oot64-1.1(sixtyfour).zip` contiene un único parche `DKR-OOT-64-1.1.xdelta` y un archivo informativo `DKR-OOT.txt`; no contiene `rom-base.json`. `LegacyModManager.prepare()` validaba correctamente la ROM importada, pero después `readBaseSpec()` asignaba `us.v80` a cualquier ZIP sin manifiesto. En una instalación con ROM US 1.0 (`us.v77`), la comparación fallaba antes de invocar el decodificador nativo. El mensaje de la captura (“declarado para US 1.1…”) reflejaba ese valor predeterminado interno, no un dato declarado por el mod.

## Corrección

1. Los `.xdelta` sueltos siguen usando la revisión limpia verificada de `game.rom`.
2. Los ZIP sin `rom-base.json` ahora heredan esa misma revisión verificada. No se adivina US 1.0 ni US 1.1 por nombre de archivo, título, notas o versión del mod.
3. Cuando existe `rom-base.json`, sigue siendo una declaración explícita: schema, `baseRomBuild` y fingerprint deben ser válidos y coincidir con la ROM importada.
4. El puente JNI permanece estricto. Confirma la base antes de decodificar, admite únicamente las revisiones habilitadas `us.v77`/`us.v80`, exige salida exacta de 12 MiB, valida la tabla de recursos y exige que la salida conserve la revisión de origen. La salida se escribe atómicamente en almacenamiento privado.
5. Se corrigieron las instrucciones del launcher, del gestor Legacy y del indicador de ROM para que expliquen la nueva regla.

## Identidad conservada

- Package ID: `org.goldenballoon.mobile`.
- Nombre visible: `V4.7.1`.
- Código incremental: `40733`.
- Motores: `libmain_us10.so` (`us.v77`) y `libmain.so` (`us.v80`).
- ABIs de distribución: ARM64 y ARMv7.
- La firma original sigue dependiendo de la keystore/alias autorizados externos; no se generó una firma distinta ni se incluyeron secretos.

## Límite

Esta corrección elimina el rechazo previo a XDelta causado por el valor predeterminado equivocado. No prueba por sí misma que el parche concreto se pueda decodificar con la ROM del dispositivo: esa confirmación requiere probar el `.xdelta` contra una ROM legítima US 1.0/1.1 correspondiente y ejecutar el APK en Android. Si el decoder rechaza el parche después de esta corrección, el error resultante ya será de decodificación, revisión real, compresión secundaria o tamaño/salida; no el falso supuesto de que todo ZIP sin manifiesto exige US 1.1.
