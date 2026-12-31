# YumePlus

Fork personal de **Yumeiro** enfocado en mejorar la detección de clasificaciones por edad, la gestión de biblioteca/categorías para anime y manga, y el control de caché y metadatos.

> **Nota:** Este es un proyecto personal y experimental. No cuenta con soporte oficial y se mantiene según uso propio.

## Versión actual

- **Última release:** `v2.14.10` (`VERSION_CODE=66`)
- Puedes descargar el APK más reciente desde la pestaña de **Releases**.

## Cambios y funciones principales

- **Clasificación por edad estilo Crunchyroll (`ALL`, `PG`, `12+`, `14+`, `16+`, `18+`):**
  - Detección automática para **anime** y **manga/manhwa/manhua/webtoon/comic/novel**.
  - Cadena de respaldo con búsqueda por alias de sinopsis, títulos alternativos y slug de URL (`Mihon → Kitsu → MangaDex → AniList → Jikan/MAL → MangaUpdates`), además de detección local ampliada en Mihon.
  - Aviso visual en el reproductor de anime y en el lector de manga (conservando la clasificación desde la ficha al cambiar de capítulo, incluyendo `ALL`).
- **Biblioteca y categorías (estilo Chimahon):**
  - Mantener pulsado el corazón para asignar múltiples categorías con checkboxes (**Editar / Cancelar / Aceptar**).
  - Crear, renombrar, reordenar y eliminar categorías personalizadas, con contadores, ordenación ampliada y badges de episodios/capítulos pendientes.
- **Ajustes → YumePlus (`Clasificación y metadatos`):**
  - Duración independiente del aviso de edad para **anime** (3–10 s) y **manga** (3–10 s).
  - Intervalo configurable de actualización de metadatos (1–24 h) con caché persistente separada para anime, manga y tráilers.
- **Interfaz de manga:**
  - Iconos/logos de proveedores de puntuación reutilizados desde anime (AniList, MAL, etc.).

## Cosas pendientes

Todavía faltan algunos detalles para terminar de separar el fork de **Yumeiro** y dejar todo en orden con la **GPL-3.0**:

- **Animación de entrada:** cambiar la actual (que sigue siendo la de Yumeiro) por una propia de YumePlus.
- **Restos del nombre e iconos:** limpiar textos, encabezados o iconos que todavía muestren la identidad de Yumeiro.
- **Licencia y créditos:** conservar el archivo `LICENSE` y los avisos originales, e ir dejando anotados los cambios en el `CHANGELOG.md`.
- **Código al día:** mantener subido el código fuente correspondiente a cada APK que salga en **Releases**.

## Descarga e instalación

1. Ve a la sección **Releases** de este repositorio.
2. Descarga el archivo `.apk` de la versión **Latest** (`v2.14.10`).
3. Instálalo en tu dispositivo Android.

## Créditos y licencia

- Proyecto base: **Yumeiro** (respetando su licencia original).
- Referencia para funciones de biblioteca/categorías: **Chimahon**.
- Distribuido bajo la licencia **GPL-3.0**. Consulta el archivo `LICENSE` para más detalles.
