# Política de seguridad

Este es un fork personal de **Yumeiro**. Las correcciones se aplican sobre la versión más reciente disponible en **GitHub Releases**.

## Versiones soportadas

Solo la última release publicada (`v2.14.10` / `Latest`) recibe cambios o correcciones. La app se actualiza instalando el APK más reciente desde Releases.

## Cómo reportar un problema

Si encuentras un fallo de seguridad, por favor no abras un *issue* público. Usa el reporte privado de GitHub desde la pestaña **Security → Report a vulnerability**.

Incluye, en lo posible:
- Versión de YumePlus
- Versión de Android
- Pasos para reproducir el problema y qué impacto observaste

## Alcance

- **En alcance:** cambios propios de YumePlus, la app, y su flujo de compilación/releases en este repositorio.
- **Fuera de alcance:** extensiones de terceros (Mihon / Aniyomi), servidores de streaming externos, listas de terceros y problemas que requieran un dispositivo con root o ya comprometido.

## Cómo verificar una descarga

Puedes comprobar el hash SHA-256 del APK descargado de **`v2.14.10`** con PowerShell:

```powershell
Get-FileHash "app-mobile-release.apk" -Algorithm SHA256

- (Los builds de YumePlus son propios de este fork y no usan la clave de firma oficial de Yumeiro.)
