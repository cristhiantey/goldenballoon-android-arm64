# Golden Balloon

Port nativo para Android (y escritorio) del clásico kart racer de Nintendo 64
de 1997, a partir del proyecto comunitario de descompilación de
**Diddy Kong Racing**. Proyecto de fans, sin afiliación con Nintendo, Rare ni
Microsoft. Lee **`DISCLAIMER.md`** antes de usarlo.

> **Este repositorio no contiene la ROM ni ningún asset del juego original**
> (sin texturas, música, modelos, fuentes ni datos de niveles). Para jugar
> necesitas tu propia copia legítima del juego, que la app lee en tu
> dispositivo.

## Versión actual: 5.0

Descarga la versión actual y consulta sus cambios en la sección
[Releases](https://github.com/cristhiantey/goldenballoon-android-arm64/releases).

El multijugador online es **experimental** y puede fallar.

## Imágenes de la interfaz

![Inicio e idiomas](docs/images/01-inicio-idiomas.png)

![Configuración](docs/images/02-configuracion.png)

![Online P2P](docs/images/03-online-p2p.png)

![Iconos vectoriales](docs/images/04-iconos-vectoriales.png)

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

La clave privada de firma **nunca** se incluye en este repositorio.

## Estructura

- `game/` — código descompilado del juego (ver `NOTICE.md` / `THIRD_PARTY.md`).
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
- 🙏 Créditos y agradecimientos a los creadores de los mods de la tienda integrada (catálogo DKR-R) y a cada autor de los personajes, texturas, pistas y paquetes disponibles en ella.

