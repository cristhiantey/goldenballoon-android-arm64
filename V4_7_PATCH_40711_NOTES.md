# Golden Balloon V4.7 · Patch 40711 — Colisiones del cohete y tirones de texturas

## Identidad y versión

- Se conserva el nombre visible `V4.7` y el paquete Android `org.goldenballoon.mobile`.
- El empaquetador queda en `versionCode=40711`, superior al PATCH10 (`40710`). La firma de actualización legítima sigue siendo externa y no se incluye ninguna clave privada.

## Cohete y recogida de objetos

- Los activadores zipper pueden impulsar a Wizpig en forma de cohete aun sin ruedas apoyadas. Se quitó además el borrado por tick de `zipperDirCorrection` en la forma personalizada: el bucle de zipper conserva su señal hasta que los solvers nativos de avión/hovercraft la procesan y aplican la alineación y el impulso. La comprobación continúa usando distancia 3D y el radio aumentado solo se aplica a esa forma; los demás personajes conservan el requisito de ruedas y el radio original.
- El cohete tiene una zona de recogida algo mayor para plátanos (hasta 75 unidades) y globos de arma (hasta 65). El resto de corredores continúa con los radios existentes. No se desactiva el filtrado por altura ni se convierten las recogidas en colisiones globales.
- En las pistas de vuelo, el cohete recibe un 15% más de respuesta horizontal del stick, limitado al rango estándar del mando. El valor global original se restaura al volver del solver, y las pistas acuáticas siguen usando el solver de hovercraft.
- Se aumenta el objetivo de velocidad de crucero de la identidad Terry, que utiliza el modelo/vehículo donante de Krunch, de 1.03x a 1.05x. El Krunch retail no se modifica; los impulsos y los boosts siguen respetando el solver original.

## Menos tirones con packs grandes

- El registro nativo mantiene una caché LRU limitada a cuatro fuentes de pack para evitar abrir y volver a parsear el directorio central ZIP por cada PNG. El caché se limpia de forma explícita al reiniciar o escanear de nuevo los packs.
- La fuente ZIP reutiliza el último resultado de búsqueda de ruta, incluida la ausencia, para evitar dos búsquedas de nombre seguidas en el mismo archivo durante `has()` + `read()`.
- Los PNG decodificados siguen usando el caché residente existente de 512 MiB. No se aumenta el uso máximo de memoria ni se desactiva ninguna validación de tamaño, CRC, ruta o dimensión.
- La caché mejora la E/S y la repetición de búsquedas; la primera decodificación de una textura que todavía no se ha usado puede continuar costando tiempo en el hilo de renderizado. No se afirma que los tirones desaparezcan por completo sin medirlo en dispositivo real.

## Verificación

- Se añaden pruebas de regresión para el zipper aéreo exclusivo del cohete, la ampliación acotada de recogidas, la sensibilidad del vuelo, el cambio de velocidad de Terry y el ciclo de vida del caché de fuentes.
- Se verifican de forma automática las pruebas Python, las pruebas/contratos host disponibles, la configuración de versión y la sintaxis de las fuentes Java. La compilación Android completa y una carrera real en dispositivo/emulador siguen siendo necesarias para confirmar FPS, latencia y sensación de manejo.
