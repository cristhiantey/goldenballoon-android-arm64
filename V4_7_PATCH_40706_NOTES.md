# Golden Balloon V4.7 — parche 40706

Este parche conserva `versionName=V4.7` y usa `versionCode=40706`, superior al parche 40705. El nombre visible no cambia a V4.8.

## Modificaciones

- Se añade en Configuración la sección **Mods y texturas**, con icono propio, pestañas **Mods** y **Texturas**, selector de archivos ZIP, inventario de paquetes y acción para retirar un paquete instalado.
- La importación escribe exclusivamente en el directorio privado `files/mods/`, nunca extrae entradas del ZIP y limita el archivo a 256 MiB / 50.000 entradas. Se aceptan los ZIP con `pack.ini` en la raíz y las texturas Rice / GLideN64 reconocidas por el cargador nativo actual.
- Se expone la opción `Content.PacksEnabled` ya implementada por el motor. Los paquetes nuevos se escanean al iniciar; por eso la UI informa que es necesario reiniciar para que el motor los cargue.
- Se separa el estado de configuración P2P de una carrera online nativa activa. Los trucos y las formas locales dejan de bloquearse simplemente porque haya P2P configurado; durante una carrera online activa permanecen bloqueados.
- Se corrige la detección de agua para el cohete en pistas mixtas: se vuelve a consultar la superficie cada frame y no se asume agua solo porque el frame anterior terminara usando el vehículo hovercraft.
- Se blinda la entrada al solver de cohete frente a estados transitorios incompletos y se direcciona su efecto de turbo al slot real del corredor, en vez del cursor global de asignación de efectos.

## Compatibilidad de mods

Golden Balloon ya disponía de un cargador nativo de paquetes de contenido y texturas. Esta actualización integra su importación/gestión en Android. Los mods ejecutables `.nrm` de DKR-R dependen de su runtime recompilado y sus hooks, por lo que no se copian ni se ejecutan en este motor nativo. Las texturas Rice / GLideN64 compatibles sí se pueden importar como ZIP.

## Validación realizada en este entorno

Pasaron los contratos estáticos de trucos/formas, los contratos de Android, la UI, los paquetes de contenido, los metadatos de versión y la ruta P2P; también pasó la batería Node del servidor de señalización (12/12 subpruebas) y la comprobación XML del icono nuevo. Las comprobaciones no sustituyen una compilación ni una partida real.

## Límites de validación

No se pudo compilar la aplicación Android ni ejecutar una carrera en un dispositivo real porque este entorno no tiene Android SDK/NDK ni SDL2 disponible. La ausencia de SDL2 impide incluso completar la configuración nativa con CMake. El crash de cohete se aborda con protecciones de estado transitorio, selección de boost slot por corredor y detección de agua re-evaluada en cada frame; aún debe validarse en el juego en cualquier pista. Los mods ejecutables `.nrm` de DKR-R no son compatibles con el runtime nativo de Golden Balloon; se integran paquetes de contenido `pack.ini` y texturas Rice / GLideN64 reconocidos por el cargador actual.
