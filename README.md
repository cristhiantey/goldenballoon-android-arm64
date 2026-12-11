# Golden Balloon

Port nativo para Android (y escritorio) del clásico kart racer de Nintendo 64
de 1997, a partir del proyecto comunitario de descompilación de
**Diddy Kong Racing**. Proyecto de fans, sin afiliación con Nintendo, Rare ni
Microsoft. Lee **`DISCLAIMER.md`** antes de usarlo.

> **Este repositorio no contiene la ROM ni ningún asset del juego original**
> (sin texturas, música, modelos, fuentes ni datos de niveles). Para jugar
> necesitas tu propia copia legal del juego, que la app lee en tu dispositivo.
> La comprobación `tools/check_no_rom.sh` garantiza que el árbol está limpio.

## Versión actual: V4.9

> **Nota de cambios V4.9:** el menú MULTIJUGADOR nativo ahora aparece
> siempre (antes nacía oculto tras un ajuste de la interfaz y no se veía
> ninguna opción de partida), la configuración de red desaparece de los
> ajustes de Android porque todo es automático dentro del juego, arreglo
> de Wi-Fi Direct (grupo anterior) y de Bluetooth (descubrimiento de
> teléfonos cercanos), y servidor de matchmaking para Cloudflare Workers
> gratuito y sin arranque en frío. El detalle completo está en
> **`CHANGELOG_V4_9.md`**.

- **Mods unificados**: tienda integrada, un solo botón «Instalar mod» que
  detecta el tipo (pack, texturas, pista o parche Legacy), biblioteca de
  ROMs e instalación en segundo plano.
- **Modo gama baja**: perfil de gráficos mínimo para teléfonos sencillos.
- Multijugador: menú siempre visible y correcciones de Wi-Fi Direct y
  Bluetooth. **El online por internet sigue en desarrollo** y necesita el
  servidor de señalización desplegado.
- Base PATCH36: validación de ROMs modificadas por XDelta con localización
  dinámica de la LUT, doble motor US 1.0 (`us.v77`) / US 1.1 (`us.v80`).
- Cambios completos, verificación y créditos: **`CHANGELOG_V4_8.md`**.

## Multijugador online

El emparejamiento por Internet necesita el servidor de señalización
desplegado una vez (gratis). Sin ese paso, el online no puede funcionar:
**`GUIA_DESPLIEGUE_SERVIDOR.md`**. El modo LAN/local y las salas con código
entre amigos funcionan sin servidor.

## Compilar (Android)

Requisitos fijados: SDK plataforma 35, Build Tools 35.0.0, NDK
28.2.13676358, CMake 3.22.1 del SDK, JDK 17, Python 3.12+.

```bash
export GB_SIGNALING_URL='https://tu-servicio-de-senalizacion.example.com'
# Solo para builds de publicación, con TU clave permanente:
export GB_RELEASE_BUILD=1
export GB_SIGNING_KEYSTORE='/ruta/segura/goldenballoon-release.keystore'
export GB_SIGNING_ALIAS='goldenballoon'
export GB_SIGNING_STORE_PASSWORD='…'   # nunca en el repositorio
bash tools/android/build_v48.sh
```

La clave privada de firma **nunca** se incluye en este repositorio. Desde la
V4.8 el proyecto usa una única clave permanente: todas las actualizaciones
firmadas con ella se instalan encima de la anterior sin error de firma.

## Estructura

- `game/` — código descompilado del juego (términos del proyecto upstream,
  ver `NOTICE.md` / `THIRD_PARTY.md`).
- `platform/` — capa nativa del port (render, audio, entrada, red, Android).
- `android/` — app Android (Java) y menú/hub del sistema.
- `server/p2p-signaling/` — servidor de emparejamiento (Node, sin
  dependencias) con sus pruebas.
- `tools/` — construcción, validación y guardas de publicación.
- `tests/`, `test/` — suites de regresión.

## Licencia y procedencia

El código propio del port se ofrece bajo la licencia MIT (`LICENSE`). El
código descompilado del juego y los componentes de terceros conservan sus
términos originales: la tabla completa está en `THIRD_PARTY.md` y el resumen
en `NOTICE.md`.

## Créditos

- **Autor y mantenedor:** Cristhiantey ([@cristhiantey](https://github.com/cristhiantey)), autor del proyecto Golden Balloon.
- **Descompilación base:** comunidad de Diddy Kong Racing (DavidSM64 y
  contribuidores).
- **V4.8/V4.9:** corrección de errores y del multijugador realizada por el
  autor con asistencia de inteligencia artificial (Muse, de Meta) para la
  auditoría y la corrección de código — ver `CHANGELOG_V4_9.md`.

Se invita a la comunidad a crear sus propias versiones y mejoras a partir de
este código, respetando `DISCLAIMER.md` y sin distribuir nunca la ROM ni
assets del juego original.
