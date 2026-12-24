package com.superflix.app.data

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.superflix.app.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnóstico: si superFLIX se cierra de golpe, al volver a abrirla se prepara un informe
 * (motivo que da Android, error, últimos pasos y registro) para poder arreglarlo.
 * Se ve en la página del móvil → «Informe del último cierre».
 */
object Diag {
    private lateinit var dir: File
    private val stepsFile get() = File(dir, "pasos.txt")
    private val javaFile get() = File(dir, "error_java.txt")
    val reportFile get() = File(dir, "informe.txt")

    /** Hay un informe nuevo (la app se cerró la última vez). */
    var crashed by mutableStateOf(false)
    /** La app se cerró de golpe: las descargas arrancan en pausa. */
    var safeMode by mutableStateOf(false); private set

    private val fmt = SimpleDateFormat("dd/MM HH:mm:ss", Locale("es"))
    private val steps = ArrayDeque<String>()

    fun install(ctx: Context) {
        dir = File(ctx.filesDir, "diagnostico").apply { mkdirs() }
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { javaFile.writeText("${fmt.format(Date())} · hilo «${t.name}»\n${Log.getStackTraceString(e)}") } catch (_: Throwable) { }
            prev?.uncaughtException(t, e)
        }
        try { check(ctx) } catch (e: Throwable) { Log.w("superFLIX", "diag", e) }
        // Los pasos de esta sesión empiezan de cero
        val old = try { stepsFile.readText() } catch (_: Exception) { "" }
        try { File(dir, "pasos_anterior.txt").writeText(old) } catch (_: Exception) { }
        step("App abierta · versión ${BuildConfig.VERSION_NAME}")
    }

    /** Apunta lo que está haciendo la app (se guardan los últimos 60 pasos). */
    @Synchronized
    fun step(s: String) {
        Log.i("superFLIX", s)
        steps.addLast("${fmt.format(Date())} [${Thread.currentThread().name}] $s")
        while (steps.size > 60) steps.removeFirst()
        try { if (::dir.isInitialized) stepsFile.writeText(steps.joinToString("\n")) } catch (_: Exception) { }
    }

    /** Cómo está superFLIX ahora mismo (para la página «Diagnóstico» del móvil). */
    fun now(): String {
        val c = com.superflix.app.App.inst; val e = com.superflix.app.App.engine; val p = com.superflix.app.App.prefs
        val last = synchronized(this) { steps.joinToString("\n") }
        return buildString {
            appendLine("superFLIX ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MODEL}")
            appendLine("Motor torrent: ${if (e.ready) "en marcha" else "PARADO ${e.startError ?: "(arrancando)"}"}")
            appendLine("Solo con VPN: ${p.vpnOnly} · VPN activa: ${Vpn.active(c)} · bloqueado: ${e.vpnBlocked}")
            val lib = Storage.libraryDir(c); val st = Storage.stagingDir(c)
            appendLine("Carpeta elegida: ${p.saveDir}")
            appendLine("Destino real: ${lib.path} · libres ${Fmt.size(Storage.free(lib))}")
            appendLine("Memoria interna: libres ${Fmt.size(Storage.free(st))}")
            appendLine("Permiso de archivos: ${Storage.hasAllFiles()}")
            e.pending.toList().forEach { appendLine("Pendiente: ${it.name.ifBlank { it.label }} · ${it.state} ${it.error ?: ""}") }
            e.items.toList().forEach { d -> val l = e.live[d.hash]; appendLine("Descarga: ${d.name} · terminada=${d.done} pausada=${d.paused} · ${l?.state ?: ""} ${l?.error ?: ""}") }
            appendLine(); appendLine("Últimos pasos:"); append(last)
        }
    }

    private fun reasonName(r: Int) = when (r) {
        ApplicationExitInfo.REASON_CRASH -> "Error de la app (Java/Kotlin)"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "Error en código nativo (motor torrent u otra librería)"
        ApplicationExitInfo.REASON_ANR -> "La app dejó de responder (ANR)"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "Android la cerró por falta de memoria"
        ApplicationExitInfo.REASON_SIGNALED -> "Cerrada por una señal del sistema"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "Cerrada por usar demasiados recursos"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "Fallo al iniciar"
        ApplicationExitInfo.REASON_EXIT_SELF -> "Se cerró ella misma"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "Cerrada por el usuario"
        ApplicationExitInfo.REASON_USER_STOPPED -> "Forzada a detenerse"
        else -> "Motivo $r"
    }

    private fun check(ctx: Context) {
        val sp = ctx.getSharedPreferences("diag", Context.MODE_PRIVATE)
        val seen = sp.getLong("seen", 0)
        val sb = StringBuilder()
        var bad = false
        if (Build.VERSION.SDK_INT >= 30) {
            val am = ctx.getSystemService(ActivityManager::class.java)
            val list = try { am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5) } catch (_: Exception) { emptyList() }
            list.maxOfOrNull { it.timestamp }?.let { if (it > seen) sp.edit().putLong("seen", it).apply() }
            val badReasons = setOf(
                    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE, ApplicationExitInfo.REASON_ANR,
                    ApplicationExitInfo.REASON_LOW_MEMORY, ApplicationExitInfo.REASON_SIGNALED, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                    ApplicationExitInfo.REASON_INITIALIZATION_FAILURE,
                )
            // El cierre malo más reciente (por encima puede estar, por ejemplo, la instalación de una actualización)
            val last = list.firstOrNull { it.timestamp > seen && it.reason in badReasons }
            run {
                if (last != null) {
                    bad = true
                    safeMode = true
                    sb.append("Cierre: ${fmt.format(Date(last.timestamp))}\nMotivo: ${reasonName(last.reason)}\n")
                    sb.append("Detalle: ${last.description}\nEstado: importancia ${last.importance} · memoria ${last.pss / 1024} MB (pss) ${last.rss / 1024} MB (rss)\n")
                    try {
                        last.traceInputStream?.use { s ->
                            val raw = s.readBytes()
                            sb.append("\n--- Traza (").append(raw.size).append(" bytes) ---\n")
                            // La de ANR es texto; la de error nativo es binaria: se sacan sus partes legibles
                            val txt = if (last.reason == ApplicationExitInfo.REASON_ANR) String(raw).take(40_000)
                            else Regex("[\\x20-\\x7E]{5,}").findAll(String(raw, Charsets.ISO_8859_1)).map { it.value }.joinToString("\n").take(40_000)
                            sb.append(txt).append('\n')
                        }
                    } catch (_: Exception) { }
                }
            }
        }
        val jf = javaFile
        if (jf.exists() && jf.lastModified() > seen - 60_000) {
            bad = true
            sb.append("\n--- Error Java/Kotlin ---\n").append(jf.readText().take(20_000)).append('\n')
            jf.delete()
        }
        if (!bad) return
        sb.append("\n--- Últimos pasos antes del cierre ---\n").append(try { stepsFile.readText() } catch (_: Exception) { "(ninguno)" }).append('\n')
        sb.append("\n--- Registro del sistema (solo de superFLIX) ---\n").append(logcat()).append('\n')
        val head = "Informe de superFLIX ${BuildConfig.VERSION_NAME}\nAparato: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.SUPPORTED_ABIS.joinToString()}\n\n"
        reportFile.writeText(head + sb.toString())
        crashed = true
    }

    private fun logcat(): String = try {
        val p = ProcessBuilder("logcat", "-d", "-v", "time", "-t", "600").redirectErrorStream(true).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor()
        out.lines().filter { l -> listOf("superFLIX", "libtorrent", "AndroidRuntime", "DEBUG", "libc", "FATAL", "Fatal", "crash", "SIG", "superflix").any { it in l } }
            .takeLast(300).joinToString("\n")
    } catch (e: Exception) { "(no disponible: ${e.message})" }

    fun report(): String = try { reportFile.readText() } catch (_: Exception) { "" }
}
