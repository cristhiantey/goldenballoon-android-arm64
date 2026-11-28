# Golden Balloon V4.7 — notas de actualización

## Correcciones

- La cola de los trucos nativos guarda el último estado solicitado por identificador bajo un único mutex; los cambios rápidos de activar/desactivar ya no se reparten entre dos máscaras independientes.
- El motor consume la cola en su límite seguro de fotograma. La interfaz informa que la solicitud se envió y no afirma que el truco ya esté activo antes de aplicarse.
- Se conserva el filtro de trucos permitidos y el bloqueo de modificaciones nativas durante sesiones online/P2P.

## Trucos, formas y fases

- **Wizpig clásico:** conserva su composición original y sus animaciones de selección.
- **Wizpig corredor:** usa el modelo independiente y el clip WALK ya validados, aumenta el tamaño visual y aplica vibración por distancia con una cadencia controlada.
- **Wizpig cohete:** usa la composición original `WIZPIGROCKET` en selección y carrera. La fase dirige el movimiento con un solucionador de vuelo basado en el módulo del cohete en pistas normales, sin entrar en el código de final cinematográfico de la revancha del jefe.
- **Terry vuelo:** fuerza el clip de vuelo validado, con el tamaño y la sincronización de animación/sonido correspondientes; el modo Automático mantiene el comportamiento clásico por vehículo.
- La opción de formas queda en Ajustes como un único interruptor para habilitarla. El cambio de forma ocurre exclusivamente en el selector nativo del juego con **L1 ◀ / R1 ▶**, texto de ayuda discreto y un aviso temporal que desaparece.
- Se conserva el marco amarillo del personaje mientras cambia la forma. Wizpig y Terry entran desde un pequeño desplazamiento lateral al cambiar; el clip de carrera de Wizpig se reproduce más despacio.
- La fase de cohete reproduce el flash/efecto de BOOST original al arrancar, sin dibujar un segundo cohete superpuesto.
- La pantalla de trucos queda organizada en dos pestañas: Personajes y Poderes. Los trucos de globos, niveles de turbo y cohete se agrupan en Poderes.
- Wizpig usa una muestra de voz original para la bocina. Terry no tiene voz propia en el banco cargado, así que se usa un efecto existente en vez de inventar una voz. Se reutilizan modelos, clips y sonidos existentes.

## Identidad y compilación

- Se mantiene el paquete `org.goldenballoon.mobile`. La compilación inicial V4.7 usó `versionCode=40701`; este parche usa `versionCode=40702` con nombre visible `V4.7`, por lo que no se presenta como V4.8.
- `tools/android/build_v47.sh` mantiene la compilación multi-ABI (ARM64 y ARMv7) y exige que las claves de publicación originales se proporcionen externamente para una compilación release.

## Verificación y límites

- Ejecutar `python3 tests/test_v45_features.py`, `python3 tests/test_v45_android_contracts.py` y `python3 tests/test_v47_tricks_and_forms.py`.
- Los reportes de fallos suministrados registran cierres solicitados y al menos una salida por presión de memoria al ir a segundo plano; no prueban que la activación de trucos provocara esos eventos.
- El código fuente incluye activos de otros jefes (por ejemplo, Tricky), pero esos activos por sí solos no forman un corredor jugable: faltan la identidad, selección, físicas y ciclo de vida completo. V4.7 no los etiqueta engañosamente como jugables; su integración completa requiere una fase adicional de desarrollo y pruebas.
- La forma de cohete y las vibraciones requieren prueba en dispositivo real para confirmar ajuste visual, sonido y rendimiento en las pistas de uso del jugador. Este paquete contiene fuente; no declara una APK compilada ni validada en hardware.


## Parche interno V4.7

- Se sincroniza la opción de corredores extra con `Content.BonusRacers` en el límite seguro del motor y se restaura a partir de la preferencia guardada de Android. Al desactivarla, los corredores extra se ocultan sin borrar el progreso desbloqueado.
- El botón central del mando abre/cierra el menú; L1/R1 recorren las pestañas y la guía del mando indica los mismos controles.
- En las formas de Wizpig y Terry, el aumento de velocidad cambia la cadencia de la animación original y se oculta el efecto de nitro de vehículo que no corresponde a caminar o volar.
- El destello del cohete se reduce en su nivel base y crece moderadamente con velocidad y turbo, reutilizando la canalización BOOST original.


## Parche de mantenimiento V4.7 — código interno 40703

- Se conserva `versionName=V4.7`; el código Android se incrementa de `40702` a `40703` para que este parche pueda reconocerse como actualización del parche previo.
- La forma Cohete de Wizpig usa una escala visual ligeramente mayor, un destello contenido en reposo que aumenta suavemente con velocidad y nivel de potenciador, y perfil/radio de colisión de avión en la simulación nativa. Se vuelve a ejecutar el ajuste nativo de rendimiento después de actualizar la forma para conservar la respuesta a los potenciadores de pista.
- La forma Corredor acompasa el clip nativo de caminata a la velocidad y a los niveles de turbo. El Wizpig clásico cambia a la variante FAST del efecto original a velocidades altas y usa un efecto de sonido existente al comenzar el impulso.
- Se rediseñan los controles táctiles con cinco estilos vectoriales, iconos dibujados por Canvas, joystick con anillos/direcciones y nueve colores configurables. Los perfiles ya guardados de estilos 0–2 conservan su significado.
- No se incluye un modelo 3D independiente de vehículo exclusivo ni una muestra nueva de motor para Wizpig clásico; esos recursos no están listos como activos separados en el proyecto. Los cambios de movimiento, hitbox y color del turbo requieren verificación en hardware.
- Validaciones estáticas superadas: contratos de formas/controlador, contratos Android y comprobaciones de UI/P2P. No se compiló APK ni se ejecutó una prueba en dispositivo porque el entorno no dispone de Android SDK/NDK. La firma de publicación debe usar la clave privada original para permitir una actualización instalada.
