# Yumeiro — mapa rápido

- App Android `:app`: Kotlin + Jetpack Compose; paquete `dev.asfakul.yumeiro`.
- Extensiones: `extension-kit/js-source/`, `extension-kit/cloudstream/`, `extension-kit/stremio-addon/`.
- Servicios/build: `server/` (TypeScript), `build-logic/` (plugins Gradle Kotlin).

## Rutas
- UI/pantallas: `app/src/main/java/dev/asfakul/yumeiro/ui/screens/` (`home/`, `library/`, `manga/`, `novel/`, `online/`, `settings/`, `video/`, `watch/`, `youtube/`, `stream/`).
- Reproductor/Media3: `app/src/main/java/dev/asfakul/yumeiro/ui/screens/video/`, `app/src/main/java/dev/asfakul/yumeiro/player/`, `app/src/main/java/dev/asfakul/yumeiro/stream/StreamMediaFactory.kt`.
- CloudStream: `app/src/main/java/dev/asfakul/yumeiro/online/ExtensionManager.kt`, `app/src/main/java/dev/asfakul/yumeiro/online/OnlineRepository.kt`, `app/src/main/java/dev/asfakul/yumeiro/sources/js/`.
- Aniyomi/Mihon: `app/src/main/java/dev/asfakul/yumeiro/sources/tachiyomi/` (`AniyomiProvider.kt`, `MihonMangaProvider.kt`, `TachiyomiExtensions.kt`).
- YouTube: `app/src/main/java/dev/asfakul/yumeiro/youtube/`, `app/src/main/java/dev/asfakul/yumeiro/ui/screens/youtube/`.
- IPTV/live: `app/src/main/java/dev/asfakul/yumeiro/stream/` (`M3uParser.kt`, `PlaylistStore.kt`, `LiveChannelFeed.kt`, `StreamResolver.kt`).
- Red/datos: `app/src/main/java/dev/asfakul/yumeiro/network/`, `app/src/main/java/dev/asfakul/yumeiro/data/`, `app/src/main/java/dev/asfakul/yumeiro/cache/`.
- Settings: `app/src/main/java/dev/asfakul/yumeiro/ui/screens/settings/` (`SettingsScreen.kt`, `SettingsCatalog.kt`, `BackupCenterScreen.kt`).

## Memorias
- **Respaldos Yumeiro Plus (v2.8.1):** `FORK_BACKUP` abre la ruta `backup`; UI en `ui/screens/settings/BackupCenterScreen.kt`.
- Al agregar o cambiar una función, crea o actualiza su memoria con qué hace, rutas, decisiones/limitaciones y versión/fecha confirmada.
- Guarda contexto estable y conciso; corrige o elimina memorias obsoletas. No inventes datos ni lleves un diario de cambios.

En cada tarea, añade aquí las rutas nuevas que hayas confirmado al buscar archivos y que sean útiles para futuras búsquedas; no agregues rutas especulativas ni irrelevantes.
No escanees todo el repositorio ni leas carpetas fuera de los archivos que el usuario mencione directamente. Trabaja solo con el contexto puntual solicitado.
