# Golden Balloon V4.7 — PATCH 8 / código 40708

Se mantiene `versionName=V4.7`, el paquete `org.goldenballoon.mobile` y la estructura de firmas/actualización del proyecto; el nuevo `versionCode` es `40708`. La modificación es una actualización de fuente; el APK no se considera validado hasta compilarlo y probar una carrera real en Android.

## Correcciones del cohete nativo

- El modo cohete valida el modelo completo mediante límites seguros y la animación requerida, en vez de exigir recuentos geométricos exactos de un único volcado de assets. Ese modo oculta el vehículo donante entero, así que la comprobación rígida de batches de coche/hover solo se conserva cuando el modo clásico necesita recortar batches.
- La malla de Wizpig hereda la transformación del corredor, pero ahora elimina explícitamente la bandera `OBJ_FLAGS_INVISIBLE` del vehículo. Así el estado de invisibilidad de una transición no se filtra al actor reemplazante.
- La composición no se bloquea indefinidamente después de ocho intentos: reintenta después de una espera más larga para recuperarse de cargas de recursos transitorias.
- La estela de turbo usa una curva smoothstep de velocidad para escalar tanto la geometría recién generada como el sprite. Se conservan los assets/paleta nativos y a velocidad máxima (`>= 18`) se fuerza `BOOST_LARGE_FAST`, el último nivel rápido original del juego. El multiplicador llega a 1.0 en el máximo para no sobredimensionar el arte final original.

## Importación nativa desde el launcher

- El launcher dispone de una acción propia **Importar mod / texturas ZIP**; copia al directorio privado y deja al runtime cargar el paquete al iniciar una partida.
- Los ZIP nativos con `pack.ini` en la raíz siguen siendo compatibles. Si `pack.ini` y sus recursos están dentro de una única carpeta de primer nivel, el launcher reempaqueta el ZIP en streaming para colocar `pack.ini` en la raíz esperada por el motor.
- El normalizador no extrae entradas al sistema de archivos, rechaza rutas inseguras y duplicadas, limita entradas y volumen descomprimido, y no instala parches de ROM Xdelta/BPS/IPS como contenido.
- El ZIP `DKR-Haunter1(sixtyfour)` adjunto es un parche Xdelta para una ROM base DKR US 1.0, no un pack `pack.ini`. No se puede convertir honestamente a contenido nativo a partir del parche por sí solo; hace falta la ROM base exacta y un port de sus recursos. La V4.7 actual solo acepta las variantes US 1.1 / EU 1.1 validadas por el proyecto, por lo que la importación devuelve un error explícito y no modifica ninguna ROM.

## Validación

Se añaden contratos estáticos para visibilidad, fallback, FX y normalización del ZIP. Esta entrega no afirma una compilación completa del APK ni una prueba de instalación/jugabilidad en dispositivo. La ejecución de SDK/NDK y la carrera real deben completarse en un entorno Android con sus herramientas y recursos presentes.
