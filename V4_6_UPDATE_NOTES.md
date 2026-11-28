# Golden Balloon V4.6 — cambios, límites y pruebas

## Interfaz
- Botón de salida al launcher recolocado como botón rojo compacto en la parte superior derecha; el pie conserva solo «Aplicar cambios» y «Aplicar y volver».
- La navegación lateral ahora está dentro de un `ScrollView`, por lo que las nueve pestañas quedan accesibles incluso en ventanas de baja altura.
- Animaciones cortas de transición de página y realce al seleccionar pestañas.
- Launcher y centro de actualizaciones usan recursos Android VectorDrawable para el icono de producto, configuración y tarjetas de novedades.

## Mando
- El panel muestra el estado detectado del mando USB/Bluetooth en vivo.
- Guía visual con cruceta/flechas y R1/R2, más una nota de que la acción exacta depende del perfil nativo y del vehículo.

## Trucos y corredores
- Exposición de flags nativos de acceso/control de T.T. y Drumstick.
- Se mantienen los códigos nativos de pistas espejo, escala de personajes, bananos, armas, niveles de potenciadores, globos de colores/turbo, zippers, tracción, aventura de dos jugadores e IA.
- Panel de guía para la variante del cohete de Wizpig: habilitar el roster de jefes, seleccionar Wizpig y elegir el avión. La segunda carrera original sigue sujeta a las condiciones/pistas del modo Aventura.
- Descripciones de las habilidades físicas ya implementadas para Taj, Wizpig y Terry; no se inventa un personaje «Nitro» porque ese identificador no está en el roster del motor de este proyecto. ROCKETFUEL corresponde al código nativo de globos azules de turbo.

## P2P y códigos de sala
- Ya no se genera un código aleatorio local que parecería compartible sin ser reservado por un servidor.
- Crear/unirse por código exige la señalización HTTPS que coordina el código y el relay. Se valida la respuesta del servidor antes de configurar el motor.
- Al crear o encontrar sala, la interfaz muestra el código de cuatro caracteres solo después de que el servidor lo reserve y el motor acepte la sala; anima el código y ofrece copiar código, copiar invitación y abrir la sala en el motor nativo.
- Sin servidor configurado, «Buscar partida rápida» abre el navegador nativo de salas; «Crear sala privada» explica cómo configurar la señalización.

## Build
- Wrapper: `tools/android/build_v46.sh`
- Version code predeterminado: `40601`; version name `V4.6`.
- Debe usarse la firma autorizada del paquete existente si se publica como actualización instalable. No se ha generado ni probado aquí un APK final firmado.

## Límites conocidos
- No se pudo afirmar que el P2P WAN funcione en dos teléfonos reales sin desplegar la señalización y probar el relay desde redes distintas.
- El servidor del repositorio se puede desplegar, pero no está publicado por este paquete en un dominio HTTPS; no se inventa un endpoint gratuito inexistente.
- No se ha compilado ni ejecutado este árbol como APK en dispositivo Android durante esta revisión. Validación ejecutada en esta revisión: contratos Android V4.6, XML de iconos, parseo sintáctico Java, comprobaciones de integración nativa y 9/9 aserciones del servicio de señalización. Estas pruebas estáticas/de servicio no sustituyen una compilación APK ni una carrera WAN real.
- Nuevos personajes/jefes fuera de Taj, Wizpig y Terry requieren modelos, animaciones, rigs, lógica de selección y pruebas dentro del motor; una etiqueta de UI no los crearía por sí sola.
