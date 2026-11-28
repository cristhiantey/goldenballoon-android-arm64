# Auditoría estática y pruebas — GoldenBalloon V4.7 PATCH14

Fecha: 26 de octubre de 2026.

## Correcciones incluidas en esta copia auditada

1. El endpoint `/v1/rooms/:code/signal` ahora responde explícitamente `403 gameplay_transport_not_enabled` para `input`, `input_batch` y sus variantes en mayúsculas. Los tipos desconocidos siguen devolviendo `400 unsupported_signal_kind`. La señalización se limita a mensajes de establecimiento/control y no aparenta transportar el tráfico de carrera.
2. Se actualizaron contratos de regresión antiguos de V4.4 para aceptar las etiquetas actuales de V4.7 (`P2P / Internet`, `Entrar a sala privada`, `Pegar código de invitación`) sin quitar la validación de la función.
3. Se corrigió una expectativa antigua de la prueba que decía `40400` cuando el wrapper V4.4 usa realmente `40401` como valor predeterminado.

## Comprobaciones ejecutadas

- `python -m pytest -q`: 27 pruebas aprobadas.
- `node --test test/server/signaling.test.js`: 5 pruebas aprobadas (incluye rechazo explícito de cuatro nombres de paquete de juego y rechazo de tipo desconocido).
- `cc -std=c11 -Wall -Wextra -Werror -Wno-unused-function tests/test_v41_p2p_udp_loopback.c ...`: prueba de loopback UDP aprobada.
- `python -m compileall -q tools/android services/android-controller test/server`: sintaxis Python correcta.
- `bash -n tools/android/build_v47.sh`: sintaxis Bash correcta.
- Se parsearon los XML del árbol de fuentes sin errores y se verificó la integridad del ZIP.

## Limitación

Este entorno no contiene Android SDK/NDK, `android.jar` ni los paquetes desktop SDL2 de `pkg-config`; por tanto aquí no se pudo ejecutar el build Android completo ni verificar el APK. La compilación multi-ABI y la verificación de APK se preparan para Google Colab en el cuaderno adjunto. Pasar las pruebas anteriores no garantiza que toda la compilación Android termine sin errores; ese resultado debe confirmarse ejecutando el cuaderno.

## Compilación objetivo

- ABI: `arm64-v8a`, `armeabi-v7a`
- Nombre visible: `V4.7`
- `versionCode`: `40714` (la aplicación Android no cambió de versión en los ajustes de pruebas/servicio descritos aquí).
- APK debug firmado y verificado por `tools/android/package_sdk.py`; no es una build de publicación firmada con la clave oficial.
