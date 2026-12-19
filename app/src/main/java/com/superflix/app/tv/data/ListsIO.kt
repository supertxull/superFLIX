package com.superflix.app.tv.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.superflix.app.tv.App
import java.io.File

/**
 * Importar / exportar las listas propias del usuario en un archivo de texto.
 * Las listas solo se guardan en la TV Box (o donde el usuario guarde el archivo), nunca en GitHub.
 *
 * Formato del archivo: una dirección por línea; las líneas que empiezan por # son comentarios.
 * También se puede importar directamente un archivo .m3u / .m3u8 con canales.
 */
object ListsIO {
    const val FILE_NAME = "superFLIX-listas.txt"

    fun exportText(): String = buildString {
        appendLine("# superFLIX · mis listas propias")
        appendLine("# Una dirección por línea. Las líneas con # se ignoran.")
        appendLine("# ¡Ojo! Si tus listas llevan usuario y contraseña, no compartas este archivo.")
        App.prefs.customLists.filter { !it.startsWith("file:") }.forEach { appendLine(it) }
        val local = App.prefs.customLists.filter { it.startsWith("file:") }
        if (local.isNotEmpty()) {
            appendLine("# Listas importadas como archivo (se exporta su contenido debajo):")
            local.forEach { u ->
                val f = File(Uri.parse(u).path ?: return@forEach)
                if (f.exists()) { appendLine("#--- ${f.name}"); append(f.readText()); appendLine() }
            }
        }
    }

    /** Devuelve cuántas listas nuevas se han añadido. Si replace = true, sustituye las actuales. */
    fun importText(ctx: Context, text: String, replace: Boolean = false): Int {
        val urls = ArrayList<String>()
        if (text.contains("#EXTINF")) {
            // Puede ser un archivo de canales M3U (o un export que incluye listas locales).
            // Solo lo que va ANTES de la cabecera #EXTM3U son direcciones de listas; sin cabecera, ninguna
            // (si no, las direcciones de cada canal se tomarían por listas).
            val head = if ("#EXTM3U" in text) text.substringBefore("#EXTM3U").substringBefore("#--- ") else text.substringBefore("#--- ").let { if ("#--- " in text) it else "" }
            head.lineSequence().map { it.trim() }.filter { it.startsWith("http", true) }.forEach { urls += it }
            val m3uParts = if (text.contains("#--- ")) text.split("#--- ").drop(1).map { it.substringAfter('\n') } else listOf(text.substring(text.indexOf("#EXTM3U").coerceAtLeast(0)))
            m3uParts.filter { it.contains("#EXTINF") }.forEachIndexed { i, part ->
                val dir = File(ctx.filesDir, "userlists").apply { mkdirs() }
                val f = File(dir, "lista_${System.currentTimeMillis()}_$i.m3u")
                f.writeText(part)
                urls += Uri.fromFile(f).toString()
            }
        } else {
            text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && it.startsWith("http", true) }.forEach { urls += it }
        }
        val before = App.prefs.customLists.size
        if (replace) {
            // Las listas importadas como archivo se conservan al sustituir las direcciones.
            App.prefs.customLists.filter { it.startsWith("file:") && it !in urls }.forEach { urls += it }
            App.prefs.customLists.filter { it !in urls }.forEach { old ->
                if (old.startsWith("file:")) Uri.parse(old).path?.let { File(it).delete() }
            }
            App.prefs.replaceCustomLists(urls.distinct())
            return urls.distinct().size
        }
        urls.distinct().forEach { App.prefs.addCustomList(it) }
        return App.prefs.customLists.size - before
    }

    fun readUri(ctx: Context, uri: Uri): String =
        ctx.contentResolver.openInputStream(uri)?.use { it.bufferedReader().readText() } ?: ""

    fun writeUri(ctx: Context, uri: Uri) {
        ctx.contentResolver.openOutputStream(uri, "wt")?.use { it.write(exportText().toByteArray()) }
    }

    /** Plan B si la TV Box no tiene selector de archivos: guarda en la carpeta Descargas. */
    fun exportToDownloads(ctx: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 29) {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, FILE_NAME)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
            if (uri != null) { writeUri(ctx, uri); true } else false
        } else {
            @Suppress("DEPRECATION")
            val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
            File(dir, FILE_NAME).writeText(exportText()); true
        }
    } catch (e: Exception) { false }
}
