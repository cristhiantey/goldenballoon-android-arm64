# Golden Balloon Android V4.0 — Room Browser

## Flujo Online actualizado

MULTIJUGADOR
→ MULTIJUGADOR ONLINE
→ personaje
→ servidores

En la pantalla de servidores:

- **L = CREAR SALA**
- **R = UNIRSE A SALA**
- **A = elegir servidor**
- **Z = volver a medir ping**
- **B = volver a personaje**

### Crear
L → servidor → pista nativa → vehículo nativo → lobby → START.

### Unirse
R → servidor → **SALAS DISPONIBLES** → elegir sala con A → lobby.

Ya no existe:
- auto-join a la primera sala (`rooms[0]`)
- creación automática de una sala si no encuentra ninguna

El navegador de salas refresca periódicamente y también manualmente con R.

Las salas usan un código reconocible de 8 caracteres:
`GB` + 2 caracteres del nombre del host + 4 hexadecimales.
Ejemplo: `GBCR4A2B`.

## Controles
Todo usa `menu_input()`, por lo que funciona tanto con mando físico como con HUD táctil habilitado.

## Servidores
Se mantiene el selector de relays públicos y el sistema de ping/jitter/pérdida.

## Capacidad
El lobby conserva hasta 6 miembros. La carrera humana simultánea sigue protegida en 4 por la arquitectura actual de entrada de V3.2.
