# Golden Balloon Android V3.2 — Local Multiplayer

V3.2 parte directamente de V3.1.1 Gold UI y conserva sus funciones existentes. El cambio principal sustituye el antiguo mando por servidor/TLS por multijugador local entre teléfonos cercanos.

## Qué implementa

- Wi‑Fi Direct sin router ni servidor de Internet.
- Bluetooth clásico mediante RFCOMM como alternativa local.
- Un teléfono host ejecuta el juego y conserva la simulación/renderizado del port.
- Hasta tres teléfonos invitados se asignan automáticamente a los puertos 2, 3 y 4.
- Los invitados ven a pantalla completa el recorte de la cámara de su jugador y no necesitan importar una ROM.
- El host amplía su propia cámara para ocupar su teléfono. Las entradas alimentan los puertos reales del juego; el modo de 2 a 4 jugadores se selecciona dentro del juego en el host.
- Tras conectarse desaparecen los botones de transporte del invitado y aparece `J2`, `J3` o `J4`; el distintivo abre la opción de desconectar.
- Al perder una conexión, el puerto afectado vuelve a estado neutro para evitar botones o stick atascados.
- No hay cuenta, token, dominio, relay, HTTP ni TLS para el multijugador.

> El host sigue renderizando internamente las vistas del juego. Cada invitado recibe su sector como imagen JPEG comprimida y ampliada a su pantalla; no ejecuta el motor ni obtiene una cámara nativa de resolución completa. Wi‑Fi Direct usa hasta 15 imágenes por segundo a 640 píxeles de ancho de captura completa; Bluetooth, hasta 8 imágenes por segundo a 320 píxeles. El rendimiento y la latencia dependen del enlace y del teléfono. La partida compartida requiere pruebas en dos dispositivos reales.

## Cómo usar Wi‑Fi Direct

1. En el teléfono host inicia el juego y abre `Configuración > General > Multijugador local · V3.2`.
2. Pulsa `Crear sala · Wi‑Fi Direct` y concede el permiso de dispositivos cercanos/ubicación cuando Android lo solicite.
3. En cada teléfono invitado abre el launcher y entra en `Mando local · Wi‑Fi Direct / Bluetooth`.
4. Pulsa `Wi‑Fi Direct`, selecciona el teléfono host y acepta cualquier diálogo de Android.
5. El host mostrará `Jugador 2`, `Jugador 3` o `Jugador 4` al conectar cada invitado.
6. En el juego del host entra al modo multijugador original y elige la cantidad de jugadores conectados.

En Android 12 o anteriores, Wi‑Fi Direct puede requerir además que la ubicación del sistema esté activada durante el descubrimiento de pares.

## Cómo usar Bluetooth

1. Empareja previamente los teléfonos desde los ajustes Bluetooth de Android.
2. En el host inicia el juego y pulsa `Crear sala · Bluetooth`. Acepta la visibilidad Bluetooth si Android la solicita.
3. En el invitado abre `Mando local · Wi‑Fi Direct / Bluetooth`, pulsa `Bluetooth` y selecciona el teléfono host emparejado.
4. El host asignará automáticamente el invitado al siguiente puerto libre.

## Protocolo local

- Wi‑Fi Direct: TCP local, puerto 37232, únicamente sobre la interfaz/red local creada por Android Wi‑Fi P2P.
- Bluetooth: RFCOMM con UUID de aplicación dedicado.
- Handshake versionado `GBV2` y asignación de asiento por el host.
- Muestras de entrada a 50 Hz (20 ms), número de secuencia y validación de rangos.
- El protocolo versión 2 envía fotogramas comprimidos del sector del invitado por la misma conexión, con límite de tamaño. Clientes de la V3.2 anterior deben actualizarse en ambos teléfonos.
- Timeout de entrada en el backend nativo libera botones/stick; desconexión explícita elimina el asiento.

## Compatibilidad

La fuente mantiene la compilación multi-ABI de V3.1.1 para `arm64-v8a` y `armeabi-v7a`, minSdk 26 y targetSdk 35. Wi‑Fi Direct y Bluetooth se declaran como características opcionales: el juego puede seguir funcionando en dispositivos que no tengan uno de esos transportes.

## Compilar

```bash
python3 tools/android/build.py --sdk-only --install-sdk --abis arm64-v8a,armeabi-v7a --jobs 2
```

El APK multi-ABI de esta revisión pasó compilación, firma y verificación estructural. Falta comprobar la presentación y latencia con dos teléfonos físicos.
