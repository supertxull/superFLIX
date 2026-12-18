<p align="center"><img src="app/src/main/res/drawable/banner.png" width="480" alt="superFLIX"></p>

# superFLIX

Gestor de torrents para Android TV, pensado para la **H96 MAX RK3528**. Pegas un enlace magnet (en la tele o desde el móvil), eliges qué archivos quieres, se descarga en la carpeta que elijas (también un disco USB) y lo ves cuando termine.

## Descarga

**https://github.com/supertxull/superFLIX/releases/latest/download/SuperFLIX.apk**

Este enlace siempre apunta a la última versión. Después, la propia app avisa cuando hay una versión nueva y se actualiza sola (misma firma que superTV).

### Instalarla en la H96 MAX
1. Abre **Downloader**, escribe la dirección de arriba y pulsa *Go*.
2. Permite instalar apps desconocidas si te lo pide y pulsa *Instalar*.
3. Al abrir superFLIX, concede **Acceso a todos los archivos** (necesario para guardar en el USB).

## Qué hace
- **Motor libtorrent** (el de qBittorrent y LibreTorrent), mediante libtorrent4j (licencia MIT).
- **Enlace magnet** desde la tele o **desde el móvil** (página dentro de tu wifi, con código y apagado automático a los 15 min). Desde el móvil también puedes subir un **.torrent** y ver el progreso.
- **Eliges qué archivos descargar** (por defecto: vídeos y subtítulos, sin "samples").
- **Carpeta a elegir**, incluido un disco USB. Avisa si el disco es **FAT32** (máx. 4 GB por archivo).
- **Barra de progreso**, velocidad, tiempo restante, pausar/reanudar.
- **Reanuda** donde lo dejó al cerrar la app o reiniciar la TV Box.
- **Al terminar deja de compartir**. Límite de subida configurable (por defecto 100 KB/s).
- **Reproducir al terminar** (casilla) y botón **Reproducir** / **Abrir con…** (VLC u otra app).
- Opción **Solo con VPN**: pausa todo si no hay ninguna VPN activa.

## Si tu TV Box no muestra la pantalla de permisos
Desde un PC con `adb`:
```
adb shell appops set com.superflix.app MANAGE_EXTERNAL_STORAGE allow
adb shell appops set com.superflix.app SYSTEM_ALERT_WINDOW allow
```
(El segundo solo hace falta para que "Reproducir al terminar" funcione con superFLIX cerrada.)

## Aviso
superFLIX es solo una herramienta. Lo que descargues y compartas es responsabilidad de quien la usa: descarga únicamente contenido que tengas derecho a obtener.
