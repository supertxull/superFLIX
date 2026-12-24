package com.superflix.app.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import android.provider.Settings
import java.io.File

object Storage {

    /** Un sitio donde guardar: la memoria interna, un USB… */
    data class Vol(val label: String, val root: File, val removable: Boolean, val ownFolder: Boolean)

    /** ¿Tiene superFLIX el permiso "Acceso a todos los archivos"? */
    fun hasAllFiles(): Boolean = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    /** Abre la pantalla del sistema para concederlo. Devuelve false si la TV Box no la tiene. */
    fun requestAllFiles(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val tries = listOf(
            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}")),
            Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION),
        )
        for (i in tries) {
            try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true } catch (_: Exception) { }
        }
        return false
    }

    const val ADB_ALL_FILES = "adb shell appops set com.superflix.app MANAGE_EXTERNAL_STORAGE allow"
    const val ADB_OVERLAY = "adb shell appops set com.superflix.app SYSTEM_ALERT_WINDOW allow"

    fun canDrawOverlays(ctx: Context) = Settings.canDrawOverlays(ctx)

    fun requestOverlay(ctx: Context): Boolean = try {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (_: Exception) { false }

    private fun volDir(v: StorageVolume): File? = try {
        if (Build.VERSION.SDK_INT >= 30) v.directory
        else v.javaClass.getMethod("getPathFile").invoke(v) as? File
    } catch (_: Exception) { null }

    /** Memoria interna y discos USB conectados. */
    fun volumes(ctx: Context): List<Vol> {
        val out = mutableListOf<Vol>()
        val sm = ctx.getSystemService(StorageManager::class.java)
        try {
            sm?.storageVolumes?.forEach { v ->
                val dir = volDir(v) ?: return@forEach
                if (v.state != Environment.MEDIA_MOUNTED) return@forEach
                val label = v.getDescription(ctx) ?: dir.name
                out += Vol(if (v.isRemovable) "$label (USB)" else "Memoria interna", dir, v.isRemovable, false)
            }
        } catch (_: Exception) { }
        if (out.none { !it.removable }) out.add(0, Vol("Memoria interna", Environment.getExternalStorageDirectory(), false, false))
        // Carpeta propia de superFLIX en cada USB: se puede escribir aunque falte el permiso,
        // pero Android la borra si desinstalas la app.
        try {
            ctx.getExternalFilesDirs(null).filterNotNull().forEach { f ->
                if (Environment.isExternalStorageRemovable(f)) {
                    val vol = out.firstOrNull { f.path.startsWith(it.root.path) }
                    out += Vol("${vol?.label ?: "USB"} · carpeta propia (sin permiso)", f, true, true)
                }
            }
        } catch (_: Exception) { }
        return out
    }

    /** Descargas/superFLIX en la memoria interna: donde va todo si no hay disco. */
    fun fallbackDir(ctx: Context): File =
        if (hasAllFiles()) File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "superFLIX")
        else File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "superFLIX")

    /** Carpeta de la biblioteca (Ajustes); si su disco no está conectado o no se puede escribir, Descargas/superFLIX. */
    fun libraryDir(ctx: Context): File {
        val d = File(com.superflix.app.App.prefs.saveDir)
        val root = volumes(ctx).firstOrNull { d.path.startsWith(it.root.path) }
        return if (root != null && root.root.exists() && canWrite(d)) d else fallbackDir(ctx)
    }

    /** Dónde se descargan los torrents antes de pasarlos al disco (memoria interna, carpeta propia de la app). */
    fun stagingDir(ctx: Context): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "descargando").apply { mkdirs() }

    /** ¿Está esta carpeta en la memoria interna? */
    fun isInternal(dir: File): Boolean = dir.path.startsWith(Environment.getExternalStorageDirectory().path) || dir.path.startsWith("/data/")

    /** Carpeta por defecto: Descargas/superFLIX si hay permiso; si no, la carpeta propia de la app. */
    fun defaultDir(ctx: Context): File =
        if (hasAllFiles()) File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "superFLIX")
        else File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "superFLIX")

    /** Comprueba de verdad que se puede escribir (crea y borra un archivo de prueba). */
    fun canWrite(dir: File): Boolean = bounded(6_000, false, dir) {
        dir.mkdirs()
        val f = File(dir, ".superflix_prueba")
        f.writeText("ok")
        val ok = f.readText() == "ok"
        f.delete()
        ok
    }

    /** Discos que no han contestado a tiempo (no se les vuelve a preguntar durante un minuto). */
    private val stuck = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Pregunta algo al disco con tiempo límite: un USB que no responde no puede dejar colgada la app. */
    private fun <R> bounded(ms: Long, default: R, dir: File, f: () -> R): R {
        stuck[dir.path]?.let { if (System.currentTimeMillis() - it < 60_000) return default }
        val out = java.util.concurrent.atomic.AtomicReference<R>(default)
        val t = Thread({ try { out.set(f()) } catch (_: Throwable) { } }, "superflix-disco").apply { isDaemon = true; start() }
        t.join(ms)
        if (t.isAlive) {
            stuck[dir.path] = System.currentTimeMillis()
            Diag.step("El disco no responde: ${dir.path}")
            return default
        }
        stuck.remove(dir.path)
        return out.get()
    }

    private val freeState = androidx.compose.runtime.mutableStateMapOf<String, Long>()
    private val freeAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** Espacio libre para las pantallas: devuelve el último dato conocido y lo renueva en segundo plano. */
    fun freeLive(dir: File): Long {
        val now = System.currentTimeMillis()
        if (now - (freeAt[dir.path] ?: 0L) > 10_000) {
            freeAt[dir.path] = now
            kotlin.concurrent.thread(name = "superflix-libre", isDaemon = true) {
                val v = free(dir)
                android.os.Handler(android.os.Looper.getMainLooper()).post { if (freeState[dir.path] != v) freeState[dir.path] = v }
            }
        }
        return freeState[dir.path] ?: 0L
    }

    fun free(dir: File): Long = bounded(4_000, 0L, dir) {
        var d: File? = dir
        while (d != null && !d.exists()) d = d.parentFile
        d?.usableSpace ?: 0L
    }

    /**
     * Intenta averiguar el formato del disco (vfat = FAT32, exfat, ntfs…) leyendo los puntos de montaje.
     * Devuelve null si no se puede saber (algunas TV Box no lo muestran).
     */
    fun fsType(ctx: Context, dir: File): String? {
        val lines = try { File("/proc/self/mounts").readLines() } catch (_: Exception) { return null }
        val entries = lines.mapNotNull { l ->
            val p = l.split(' ')
            if (p.size >= 3) Pair(p[1].replace("\\040", " "), p[2]) else null
        }
        val virtual = setOf("fuse", "sdcardfs", "esdfs", "tmpfs", "overlay", "rootfs", "bind")
        // 1) Buscar por el identificador del volumen (p. ej. /mnt/media_rw/1234-ABCD)
        val uuid = try { ctx.getSystemService(StorageManager::class.java)?.getStorageVolume(dir)?.uuid } catch (_: Exception) { null }
        if (uuid != null) {
            entries.filter { it.first.endsWith("/$uuid") && it.second !in virtual }.firstOrNull()?.let { return it.second.lowercase() }
        }
        // 2) Punto de montaje más largo que contenga la carpeta
        val path = dir.absolutePath
        entries.filter { path == it.first || path.startsWith(it.first.trimEnd('/') + "/") }
            .filter { it.second !in virtual }
            .maxByOrNull { it.first.length }?.let { if (it.first != "/") return it.second.lowercase() }
        return null
    }

    fun isFat32(ctx: Context, dir: File): Boolean = fsType(ctx, dir) in setOf("vfat", "msdos", "fat", "fat32")

    const val FAT_LIMIT = 4L * 1024 * 1024 * 1024 - 1

    fun fsLabel(t: String?): String = when (t) {
        null -> "formato desconocido"
        "vfat", "msdos", "fat", "fat32" -> "FAT32"
        "exfat", "texfat", "sdfat" -> "exFAT"
        "ntfs", "ntfs3", "tntfs", "ufsd", "fuseblk" -> "NTFS"
        "ext4", "f2fs" -> "memoria interna ($t)"
        else -> t
    }
}
