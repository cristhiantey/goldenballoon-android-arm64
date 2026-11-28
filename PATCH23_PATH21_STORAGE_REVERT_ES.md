# PATCH23 — almacenamiento restaurado a PATCH21

- Retirados `AppStorage.java`, los perfiles `internal/external` y los scripts de build que los generaban.
- Java vuelve a usar `Context.getFilesDir()` para ROM, mods, partidas, preferencias y diagnósticos.
- El motor nativo vuelve a `SDL_AndroidGetInternalStoragePath()`.
- `package_sdk.py` ya no genera `BuildFeatures.STORAGE_PROFILE` ni acepta `GB_STORAGE_PROFILE`.
- Se mantienen los cambios de interfaz PATCH23, el aviso de ROM, el P2P/ajustes de PATCH22 y `versionCode=40723`.
- Esta corrección revierte el comportamiento de almacenamiento; no convierte PATCH23 en PATCH21 ni elimina las demás mejoras intermedias.
