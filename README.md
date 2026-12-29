# Golden Balloon

Port nativo para Android (y escritorio) del clásico kart racer de Nintendo 64
de 1997, a partir del proyecto comunitario de descompilación de
**Diddy Kong Racing**. Proyecto de fans, sin afiliación con Nintendo, Rare ni
Microsoft. Lee **`DISCLAIMER.md`** antes de usarlo.

> **Este repositorio no contiene la ROM ni ningún asset del juego original**
> (sin texturas, música, modelos, fuentes ni datos de niveles). Para jugar
> necesitas tu propia copia legal del juego, que la app lee en tu dispositivo.
> La comprobación `tools/check_no_rom.sh` garantiza que el árbol está limpio.

## Versión actual: 5.0

> **Golden Balloon 5.0** ya está disponible en la sección
> [Releases](https://github.com/cristhiantey/goldenballoon-android-arm64/releases),
> donde están los cambios completos de esta versión. El proyecto no incluye
> assets ni ROM: necesitas tu copia legítima del juego.

- **Interfaz premium violeta**, con la misma estructura de siempre y 37
  iconos vectoriales nuevos.
- **Desplegables suaves**, sin el fondo blanco de versiones anteriores.
- **Idiomas**: español, inglés y portugués, con detección automática o
  elección manual.
- **Bienvenida de novedades** al actualizar, con aviso y descarga de la
  actualización dentro de la propia app.
- **Partida rápida** contra jugadores al azar y **sala con amigos** por
  código.
- **Multijugador online EXPERIMENTAL**, con servidor propio: puede fallar.
  Para encontrarse, todas las personas deben usar la misma versión y la
  misma ROM.

## Imágenes de la interfaz

![Inicio e idiomas](docs/images/01-inicio-idiomas.png)

![Configuración](docs/images/02-configuracion.png)

![Online P2P](docs/images/03-online-p2p.png)

![Iconos vectoriales](docs/images/04-iconos-vectoriales.png)

## Multijugador online

El multijugador online es **experimental** y puede fallar. Incluye partida
rápida contra jugadores al azar y sala con amigos por código, con servidor
propio creado para el proyecto. Para encontrarse, todas las personas deben
usar la misma versión de la app y la misma ROM. El modo LAN/local sigue
funcionando sin servidor.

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
- `docs/images/` — imágenes de la interfaz.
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
- Desarrollo realizado por el autor con la ayuda de la inteligencia
  artificial.

Se invita a la comunidad a crear sus propias versiones y mejoras a partir de
este código, respetando `DISCLAIMER.md` y sin distribuir nunca la ROM ni
assets del juego original.
