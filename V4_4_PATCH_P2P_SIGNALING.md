# Golden Balloon V4.4 — parche correctivo de señalización

## Incluido en este parche

- Mantiene el nombre de versión `V4.4` y el `versionCode` predeterminado `40400`; el wrapper de compilación exige que sea mayor que `40300` (V4.3) y el script de empaquetado coloca ambos valores en el manifest generado.
- Mantiene el modo local separado de la nueva sección de Internet.
- Añade interfaz para URL del servidor, crear sala, copiar invitación completa, extraer un código de un texto pegado, unirse por código y buscar partida rápida de dos jugadores.
- Añade servidor desplegable de señalización en `server/p2p-signaling`, API HTTP, códigos de cuatro caracteres, tokens de sala, expiración, límite de tamaño, rate limit básico, comprobación de versión y cola de matchmaking dúo.
- Añade pestaña Repositorio con enlaces oficiales proporcionados por el autor.
- No incluye ROM ni contenido comercial.

## Límite importante

Este parche implementa la capa de señalización y matchmaking, no la conexión de carrera completa. `server.js` rechaza expresamente los mensajes `input` y `state`; no se falsea la funcionalidad del juego. Para carreras por Internet falta integrar un stack WebRTC/ICE nativo (o un relay propio de paquetes de juego) con `online_session`/`MatchTransport`, autenticación de pares, cifrado, manejo de jitter/retransmisión y pruebas de dos dispositivos en redes diferentes. Hasta entonces, la UI lo declara explícitamente.

## Despliegue del servicio

Consultar `server/p2p-signaling/README.md`. En producción usar HTTPS. El almacenamiento de salas es en memoria; antes de escalar a varias réplicas se debe migrar a un store compartido y aplicar límites de abuso distribuidos.

## Firma y actualización

El empaquetador predeterminado usa `GB_VERSION_CODE=40400`, `GB_VERSION_NAME=V4.4`; el build release exige `GB_SIGNING_KEYSTORE`, `GB_SIGNING_ALIAS` y las contraseñas por entorno. No se incluye clave privada. No se afirma que el APK resultante pueda actualizar V4.2 hasta comparar la firma con el APK publicado y firmar con la clave original.
