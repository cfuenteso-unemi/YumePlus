# Yumeiro — mapa rápido

- Android `:app`: Kotlin + Jetpack Compose; paquete `dev.asfakul.yumeiro`.
- Extensiones: `extension-kit/js-source/`, `cloudstream/`, `stremio-addon/`; servicios/build: `server/` (TS), `build-logic/` (Gradle Kotlin).
- Versión de release: `version.properties` (`VERSION_NAME`, `VERSION_CODE`), leído por `app/build.gradle.kts`.

## Rutas
- UI: `app/src/main/java/dev/asfakul/yumeiro/ui/screens/` (`home/`, `library/`, `manga/`, `novel/`, `online/`, `settings/`, `video/`, `watch/`, `youtube/`, `stream/`).
- Explorar y raíz Compose: `ui/screens/online/ExploreScreen.kt`, `ui/screens/MTPlayerApp.kt`; preferencias de fuentes: `fork/ExploreSources.kt`.
- Reproductor/Media3: `ui/screens/video/`, `player/`, `stream/StreamMediaFactory.kt`.
- CloudStream: `online/ExtensionManager.kt`, `online/OnlineRepository.kt`, `sources/js/`; Mihon/Aniyomi: `sources/tachiyomi/` (`AniyomiProvider.kt`, `MihonMangaProvider.kt`, `TachiyomiExtensions.kt`).
- Hub de fuentes/extensiones: `ui/screens/sources/SourcesHubScreen.kt`, `ui/screens/online/ExtensionsScreen.kt`.
- Novedades: `fork/NewsScreen.kt`; progreso de biblioteca: `fork/UpdateProgress.kt`, `ui/components/LibraryUpdateProgressBanner.kt`; workers: `fork/MangaUpdateWorker.kt`, `fork/NovelUpdateWorker.kt`, `online/NewEpisodesWorker.kt`.
- Migración masiva: `fork/SourceMigration.kt`, `fork/ShelfSelection.kt`.
- YouTube: `youtube/`, `ui/screens/youtube/`; IPTV/live: `stream/` (`M3uParser.kt`, `PlaylistStore.kt`, `LiveChannelFeed.kt`, `StreamResolver.kt`).
- Red/datos/cache: `network/`, `data/`, `cache/`; settings: `ui/screens/settings/` (`SettingsScreen.kt`, `SettingsCatalog.kt`, `BackupCenterScreen.kt`).
- Chimahon búsqueda: `C:\dev\chimahon-ref\app\src\main\java\eu\kanade\presentation\browse\GlobalSearchScreen.kt`, `browse\anime\GlobalAnimeSearchScreen.kt`, `browse\novel\GlobalNovelSearchScreen.kt`.
- Chimahon feeds: `C:\dev\chimahon-ref\app\src\main\java\eu\kanade\presentation\browse\BrowseSourceScreen.kt`, `browse\anime\AnimeSourcesScreen.kt`, `browse\novel\NovelSourcesScreen.kt`; componentes: `browse\components\GlobalSearchToolbar.kt`, `GlobalSearchCardRow.kt`, `BrowseSourceToolbar.kt`.

## Memorias
- Respaldos Yumeiro Plus (v2.8.1): `FORK_BACKUP` abre `backup`; UI `ui/screens/settings/BackupCenterScreen.kt`.
- Extensiones APK (v2.9.0): `sources/tachiyomi/TachiyomiExtensions.kt` instala APK con PackageInstaller o privado; gestión/importación en `SourcesHubScreen.kt` y `UniversalAddUi.kt`; receiver `TachiyomiInstallResultReceiver.kt`.
- Fuentes/web (v2.9.0): `online/OnlineSession.kt` precalienta proveedores; `fork/ChimaFicha.kt` resuelve URL web relativa; `online/OnlineRuntime.kt` presenta 429 amigable.
- Explorar/update (v2.9.0): selector Anime/Manga/Novelas filtra Buscar/Fuentes y sincroniza estantes de Extensiones y Novedades; las novedades respetan la fuente seleccionada. Hub, historial, fijadas y selección múltiple en `ExploreScreen.kt`; progreso global en `UpdateProgress.kt` y `LibraryUpdateProgressBanner.kt`.
- Al cambiar funciones, actualizar memoria con propósito, rutas y versión confirmada; mantener contexto estable y conciso, sin diario de cambios.
- Añade solo rutas nuevas confirmadas y útiles; no inventes rutas ni datos.
No escanees todo el repositorio ni leas carpetas fuera de los archivos que el usuario mencione directamente. Trabaja solo con el contexto puntual solicitado.
