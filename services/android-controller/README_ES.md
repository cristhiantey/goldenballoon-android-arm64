# Servidor de mandos Android — experimental

Este servicio transporta entradas de mando, no partidas, ROMs, vídeo ni audio.
Un teléfono anfitrión ejecuta el juego; hasta tres teléfonos envían controles
como jugadores locales P2–P4. Necesitan ver la pantalla anfitriona por otro medio.
El cliente está en el mismo APK: «Usar este teléfono como mando por internet».
El anfitrión usa ⚙ → Conexión por internet → Configurar servidor y abrir sala.

## Preparación por el propietario del servidor

Requisitos: Python 3.10+ y un dominio con certificado TLS válido. No hay
dependencias pip. No se ha contratado ni desplegado infraestructura.
El dominio debe resolver al servidor y el puerto TCP elegido debe ser accesible.

```sh
python3 relay.py --bind 0.0.0.0 --port 8443 --cert /ruta/fullchain.pem --key /ruta/privkey.pem
```

Por defecto escucha solo 127.0.0.1; 0.0.0.0 hace explícita la exposición.
La clave privada TLS pertenece al servidor: no se distribuye con el juego.
Ejecuta el proceso con usuario sin privilegios y restringe permisos de la clave.
Esto es TCP/TLS, NO WebSocket ni HTTP. No funciona colocando simplemente una
URL wss:// de otro juego o un servidor web genérico.

1. En el anfitrión introduce dominio (sin protocolo), puerto, sala y clave.
   La interfaz genera una clave aleatoria; puedes copiarla manualmente.
2. Abre primero la sala anfitriona; una segunda conexión anfitriona se rechaza.
3. Los mandos introducen el mismo dominio/puerto/sala/clave.
4. Se asigna la primera plaza libre entre P2–P4. Entra en un modo local
   multijugador del juego o habilita Aventura multijugador.
5. Cierra ajustes para reanudar la partida. «Desconectar mandos remotos»
   cierra la sala; las conexiones se cierran también al pasar a segundo plano.
6. Reconecta manualmente si se pierde la red. Los secretos no se guardan.

El certificado debe ser confiable para Android y corresponder al dominio.
No existe opción «aceptar cualquier certificado». Los certificados de prueba
autofirmados se rechazan por defecto; usa un certificado válido de tu servidor.
Los mandos físicos tienen prioridad en su plaza: desconéctalos si necesitas
usar esa misma plaza con un mando remoto.

## Protocolo v1

UTF-8, un objeto JSON por línea; máximo 1024 bytes, TLS 1.2 o superior.

Saludo:
```json
{"v":1,"type":"hello","role":"host","room":"mi-sala","token":"CLAVE_ALEATORIA_DE_AL_MENOS_24_CARACTERES"}
```
Un mando usa role=pad. La respuesta ready incluye slot (0 anfitrión, 1–3 mandos).

El anfitrión manda {"type":"ping"} cada 250 ms. El mando envía aproximadamente
25 estados por segundo, incluso cuando está quieto:
```json
{"type":"input","seq":1,"buttons":32768,"x":0,"y":0}
```
seq crece dentro de cada conexión; x/y están entre -80 y 80. buttons es una
máscara N64 de 16 bits: A=0x8000, B=0x4000, Z=0x2000, Start=0x1000,
L=0x0020, R=0x0010, C↑=8, C↓=4, C←=2, C→=1.
El relay añade slot y present: el cliente no puede elegir/falsear la plaza.
La desaparición de un mando envía estado neutro con present=false.

La app mantiene un único último estado por plaza, no una cola creciente.
Tras 500 ms sin actualizar lo neutraliza manteniendo temporalmente la plaza.
El servidor cierra conexiones sin mensajes durante 5 s; al desconectar libera
la plaza. El relay limita a 100 mensajes/s por conexión, 32 salas y 128 clientes.
Los secretos se comparan mediante SHA-256 y comparación de tiempo constante;
no se almacenan en disco. Las salas desaparecen al cerrar el anfitrión.

## Límites antes de exponerlo ampliamente

Es un prototipo privado: no tiene cuentas, moderación, persistencia de salas,
protección completa contra abuso/DDoS ni recuperación automática. Un atacante
puede intentar ocupar las salas/cupos. Mantén inicialmente acceso restringido
por firewall/VPN y añade controles de admisión y cuotas antes de un lanzamiento
público. Una clave de sala permite controlar la partida: compártela solo con
jugadores de confianza. No publiques claves reales, certificados privados o ROMs.

TCP puede acumular latencia bajo pérdida de paquetes. No hay predicción,
rollback ni sincronización entre copias independientes del juego. No equivale
a juego online completo ni a streaming. No se ha validado una sesión entre
dispositivos Android por internet.

## Pruebas

```sh
python3 -m unittest discover -s services/android-controller -p 'test_*.py' -v
```

Ejecuta desde la raíz del proyecto. Las siete pruebas usan loopback. Una prueba
TLS genera certificado y clave temporales con OpenSSL, comprueba autenticación,
nombre y confianza, y elimina el material temporal al terminar. El resto
ejercita el protocolo sin TLS únicamente en loopback; serve() exige TLS.
