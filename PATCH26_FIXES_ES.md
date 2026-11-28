# Golden Balloon V4.7.1 — PATCH26

## Corrección de compilación Java

Se corrige el error `GameActivity cannot be converted to LinearLayout` en `GameActivity.java:270`. `GameActivity` hereda de `SDLActivity` y no es un `LinearLayout`, mientras que `MobileUi.text(...)` exige un `LinearLayout` como primer parámetro.

El indicador de revisión ROM ahora se construye directamente con `new TextView(this)`, se asigna su texto con `RomBuildInfo.indicator(selectedRomBuild)` y después se añade al `RelativeLayout` existente. Se conservan el texto del indicador, el estilo, la posición y el tiempo de visualización.

## Integración

- Se actualiza el contrato de regresión para garantizar que la llamada incompatible no vuelva a aparecer.
- Se incrementa el `versionCode` predeterminado a `40726`; el nombre visible de la aplicación se mantiene en `V4.7.1`.
- Se conservan los dos motores nativos US 1.0/1.1 de PATCH25.

## Validación

Las pruebas automatizadas del repositorio se ejecutan como parte de esta entrega. Una compilación Android completa requiere SDK/NDK instalados; no se afirmará que el APK compila si ese entorno no está disponible.
