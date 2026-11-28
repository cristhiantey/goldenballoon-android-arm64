# Golden Balloon Android V4.2 — cambios y compilación

## Actualización desde V4.0/V4.1

Se conserva el identificador `org.goldenballoon.mobile`, el almacén
`mobile-settings.json`, la ruta de ROM, los guardados y el protocolo online V4.0.
El código de versión por defecto sube a `40200`. **El APK de actualización debe
firmarse con la misma clave que firmó la V4.0 instalada.** Configure
`GB_SIGNING_KEYSTORE`, `GB_SIGNING_ALIAS` y `GB_SIGNING_STORE_PASSWORD` (y, si
corresponde, `GB_SIGNING_KEY_PASSWORD`). Una clave debug regenerada no sirve
para actualizar otra instalación firmada con una clave diferente.

## Controles

El editor añade estilos sólido, aro y relieve 3D dibujado con Canvas; seis
colores y tres distribuciones. Conserva posición, tamaño y opacidad por botón.
Exporta perfiles `goldenballoon-hud` V3 e importa perfiles V1/V2, JSON y el
arreglo de 22 coordenadas anterior. El relieve es un efecto visual 2D, no una
malla 3D del motor.

## Contenido

Esta variante no muestra el apartado de mods ni ofrece controles para importar,
explorar o eliminar packs desde la interfaz. Se conserva el lector nativo de
packs existentes para no alterar otros componentes del motor. No se distribuyen
ROMs ni contenido de terceros dentro del APK.

## Conexión directa

El menú P2P oculta la selección técnica del servidor. El servicio de encuentro
actual aún se usa para descubrir salas y negociar direcciones; luego se prueba
UDP directo entre pares. Se corrigieron el token saliente y la conservación de
la acción Crear/Unirse. El lobby comunica DIRECTO o RELAY y solo permite Start
cuando ambos jugadores terminaron la selección. El canal conserva respaldo
relay para NAT/cortafuegos que no permiten UDP directo. Es una implementación
STUN/UDP IPv4 de mejor esfuerzo; no es ICE completo, no cifra la carga útil y
no garantiza conexión directa en todas las redes ni búsqueda universal entre
servicios independientes. Es necesaria una prueba WAN con dos teléfonos para
validar la experiencia final.

## Compilación

```bash
python3 tools/android/build.py --sdk-only --install-sdk \
  --abis arm64-v8a,armeabi-v7a --jobs 2
```

La ZIP ligera omite el SDK/NDK y los archivos comprimidos de dependencias;
`build.py` los obtiene durante la primera compilación. La firma de publicación
se aporta externamente mediante las variables indicadas arriba.
