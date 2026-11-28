# PATCH27 — cambios de arranque y diagnóstico

Versión visible: `V4.7.1`. Código interno: `40727`.

## Qué cambia

1. El cargador obtiene el tamaño real de cada tabla desde el accessor del asset y limita los recorridos de terminadores por la longitud del recurso.
2. El tamaño del subrecurso de magic codes y la longitud enviada a `decrypt_magic_codes()` se expresan explícitamente en bytes: `(endWord - startWord) * sizeof(s32)`. Se registra además `sizeof(s32)` y se verifica que el tamaño coincida con el accessor. La conversión de endianness ocurre después de descodificar, una sola vez.
3. El validador nativo devuelve la primera condición estructural fallida: buffer nulo/corto, tabla vacía, bloque de índices fuera de límites, primer offset que no coincide con el fin del bloque de índices, offset anterior al payload, offset fuera del recurso o cadena sin terminador NUL. Se conservan las mismas condiciones de aceptación y no se aceptan estructuras sospechosas por tolerancia.
4. Si falla la comprobación, el validador restaura las conversiones parciales de halfwords, el cargador registra un error recuperable y solicita salir de la sesión en lugar de abortar el proceso.
5. Los mensajes de arranque permiten cruzar la biblioteca solicitada/cargada en Java con la revisión completa validada por el motor, el perfil de compilación y los límites de LUT.
6. El distintivo de juego se desvanece después de aproximadamente 1,5 segundos y se retira tras una animación alfa de 250 ms.

## Causa raíz: conclusión actual

**La condición específica que falla en la ROM US 1.0 todavía no puede afirmarse.** La causa verificable en el código del informe original es que `game/src/objects.c::allocate_object_pools()` reducía cualquier fallo de `platform/asset_swap.c::asset_swap_misc_magic_codes()` al mensaje único `decrypted magic-code table failed structural validation`, y después llamaba a `abort()`. Así se perdía el primer predicado violado y no se podía distinguir entre índices, tamaños, endian, offsets o terminación de cadenas.

El parser actual contiene un supuesto documentado para US 1.1 (`29` entradas, bloque de índices de `176` bytes) y el enum `ASSET_MISC` es compartido; `VERSION_us_v77` por sí solo no convierte en específicos de versión los valores de la enumeración. Sin extraer la tabla de una imagen completa que haya pasado la huella estricta no hay base para afirmar que el índice compartido sea incorrecto, cambiarlo ni asignar una estructura US 1.0 distinta.

La corrección entregada es por ello una **instrumentación diagnóstica y endurecimiento del manejo de errores**, no una declaración de que ya se solucionó el arranque de US 1.0. El arreglo de compatibilidad final deberá seguir al primer registro real `condition=...` de una ROM US 1.0 legítima; si demuestra un layout diferente, se implementará el adaptador específico mínimo y luego se probará US 1.1 para regresiones.
