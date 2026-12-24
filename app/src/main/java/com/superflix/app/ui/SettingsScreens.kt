package com.superflix.app.ui

import androidx.compose.foundation.background
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.SdStorage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.runtime.DisposableEffect
import com.superflix.app.App
import com.superflix.app.BuildConfig
import com.superflix.app.data.Fmt
import com.superflix.app.data.Storage
import com.superflix.app.data.Library
import com.superflix.app.data.Vpn
import kotlinx.coroutines.launch
import java.io.File

@Composable
private fun Section(title: String, sub: String? = null) {
    Spacer(Modifier.height(18.dp))
    Text(title, style = T.h2)
    if (sub != null) Text(sub, style = T.small)
    Spacer(Modifier.height(8.dp))
}

/** Vuelve a leer permisos al regresar de los ajustes del sistema. */
@Composable
private fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = LifecycleEventObserver { _, ev -> if (ev == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    return tick
}

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val prefs = App.prefs
    val first = remember { FocusRequester() }
    val tick = rememberResumeTick()
    val allFiles = remember(tick) { Storage.hasAllFiles() }
    val overlay = remember(tick) { Storage.canDrawOverlays(ctx) }
    val vpnNow = remember(tick, prefs.vpnOnly, App.engine.vpnBlocked) { Vpn.active(ctx) }
    val dir = File(prefs.saveDir)
    val fs = remember(prefs.saveDir, tick) { Storage.fsType(ctx, dir) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 28.dp), contentPadding = PaddingValues(top = 14.dp, bottom = 40.dp)) {
        item {
            TopBar(Tab.SETTINGS, first)
        }
        item {
            Section("Carpetas")
            Text("Películas y series (y destino de las descargas)", style = T.title)
            Text("${prefs.saveDir} · libre ${Fmt.size(Storage.freeLive(dir))} · ${Storage.fsLabel(fs)}", style = T.small)
            if (fs != null && Storage.fsLabel(fs) == "FAT32") {
                Spacer(Modifier.height(6.dp))
                Banner("FAT32: no admite archivos de más de 4 GB. Para películas grandes usa un disco en NTFS o exFAT.")
            }
            Spacer(Modifier.height(6.dp))
            Btn(Icons.Rounded.Folder, "Cambiar", { Nav.go(Screen.Folder("save")) })
            Spacer(Modifier.height(12.dp))
            Text("Música y fotos", style = T.title)
            Text(prefs.musicDir.ifBlank { "Sin elegir: se usan los discos USB enteros" }, style = T.small)
            Spacer(Modifier.height(6.dp))
            Btn(Icons.Rounded.Folder, "Cambiar", { Nav.go(Screen.Folder("music")) })
            Spacer(Modifier.height(8.dp))
            Text("Sin disco conectado, las descargas van a ${Storage.fallbackDir(ctx).path}.", style = T.small)
        }
        item {
            Section("Descargas", "Se puede cambiar en cada descarga.")
            Choice(prefs.stagedDefault, "Memoria interna y luego al disco", "Recomendado · el disco solo trabaja al final", { prefs.setStaged(true) }, Modifier.width(460.dp))
            Spacer(Modifier.height(6.dp))
            Choice(!prefs.stagedDefault, "Directo al disco duro", "Para descargas muy grandes o muchos archivos", { prefs.setStaged(false) }, Modifier.width(460.dp))
        }
        item {
            Section("Reproductor", "ExoPlayer con FFmpeg para el audio; VLC lee casi todo (AVI, 10 bits, DTS, PGS…).")
            Choice(!prefs.vlcAlways, "Automático", "ExoPlayer y, si no puede, VLC", { prefs.chooseVlc(false) }, Modifier.width(460.dp))
            Spacer(Modifier.height(6.dp))
            Choice(prefs.vlcAlways, "Siempre VLC", "Si algún vídeo va a tirones o sin sonido", { prefs.chooseVlc(true) }, Modifier.width(460.dp))
        }
        item { TmdbSection() }
        item {
            Section("Permisos")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (allFiles) "✓ " else "✗ ") + "Acceso a todos los archivos (para guardar en el USB)", style = T.title, modifier = Modifier.weight(1f))
                if (!allFiles) Btn(null, "Conceder", { if (!Storage.requestAllFiles(ctx)) Toast.show("Esta TV Box no tiene esa pantalla: usa el comando adb de abajo") })
            }
            if (!allFiles) Text("Si tu TV Box no muestra esa pantalla, desde un PC: ${Storage.ADB_ALL_FILES}", style = T.small)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (overlay) "✓ " else "✗ ") + "Mostrar sobre otras apps (para «Reproducir al terminar» con superFLIX cerrada)", style = T.title, modifier = Modifier.weight(1f))
                if (!overlay) Btn(null, "Conceder", { if (!Storage.requestOverlay(ctx)) Toast.show("Esta TV Box no tiene esa pantalla: usa el comando adb de abajo") })
            }
            if (!overlay) Text("Alternativa desde un PC: ${Storage.ADB_OVERLAY}", style = T.small)
        }
        item {
            Section("Límite de subida", "Mientras descarga, compartes; al terminar deja de compartir.")
            Choices(listOf(25, 50, 100, 250, 500), prefs.upKBps, { "$it KB/s" }) { prefs.setUp(it); App.engine.applyLimits() }
            Section("Límite de bajada")
            Choices(listOf(0, 1024, 2048, 5120, 10240), prefs.downKBps, { if (it == 0) "Sin límite" else "${it / 1024} MB/s" }) { prefs.setDown(it); App.engine.applyLimits() }
        }
        item {
            Section("Privacidad", "Con superFLIX tu IP es visible para los demás usuarios.")
            Check(prefs.vpnOnly, "Solo descargar con VPN activa", { prefs.setVpn(it) }, Modifier.width(420.dp),
                sub = if (vpnNow) "Ahora mismo: VPN activa ✓" else "Ahora mismo: no hay VPN")
        }
        item {
            Section("Actualizaciones")
            Row(verticalAlignment = Alignment.CenterVertically) {
                val av = App.updater.available
                if (av != null) Btn(Icons.Rounded.SystemUpdate, "Instalar versión 1.0.${av.first}", { App.scope.launch { App.updater.downloadAndInstall() } }, accent = true)
                else Btn(Icons.Rounded.SystemUpdate, "Buscar actualización", { App.scope.launch { App.updater.check() } })
                Spacer(Modifier.width(12.dp))
                Text("superFLIX ${BuildConfig.VERSION_NAME}  ·  ${App.updater.state}", style = T.small)
            }
            Spacer(Modifier.height(30.dp))
            Text("Motor: libtorrent (libtorrent4j, licencia MIT) · Reproductor: Media3", style = T.small.copy(color = C.dim))
        }
    }
    LaunchedEffect(Unit) { try { first.requestFocus() } catch (_: Exception) { } }
}

@Composable
private fun Choices(values: List<Int>, current: Int, label: (Int) -> String, onPick: (Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
        items(values) { v -> Btn(if (v == current) Icons.Rounded.Check else null, label(v), { onPick(v) }, accent = v == current) }
    }
}

/** Explorador de carpetas manejable con el mando. */
@Composable
fun FolderScreen(target: String = "save") {
    val ctx = LocalContext.current
    var cur by remember { mutableStateOf<File?>(null) } // null = lista de discos
    val vols = remember { Storage.volumes(ctx) }
    val first = remember { FocusRequester() }
    val dirs = remember(cur) {
        cur?.listFiles()?.filter { it.isDirectory && !it.name.startsWith(".") }?.sortedBy { it.name.lowercase() } ?: emptyList()
    }
    val root = cur?.let { c -> vols.filter { c.path.startsWith(it.root.path) }.maxByOrNull { it.root.path.length } }

    fun choose(d: File) {
        if (target != "music" && !Storage.canWrite(d)) {
            Toast.show(if (!Storage.hasAllFiles()) "No se puede escribir aquí: falta el permiso «Acceso a todos los archivos»" else "No se puede escribir aquí (¿disco de solo lectura?)")
            return
        }
        if (target == "music") {
            App.prefs.chooseMusicDir(d.absolutePath)
            Toast.show("Carpeta de música y fotos elegida")
            com.superflix.app.tv.App.scope.launch { com.superflix.app.tv.App.library.scan() }
        } else {
            App.prefs.chooseSaveDir(d.absolutePath)
            Toast.show(if (Storage.isFat32(ctx, d)) "Carpeta elegida. Ojo: disco FAT32 (máx. 4 GB por archivo)" else "Carpeta elegida")
            Library.scan(ctx)
        }
        Nav.back()
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 60.dp, vertical = 30.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn(Icons.Rounded.ArrowBack, "", { Nav.back() })
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(if (target == "music") "Carpeta de música y fotos" else "Carpeta de películas y series", style = T.h1)
                Text(cur?.absolutePath ?: "Elige un disco", style = T.small, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(16.dp))
        if (cur != null) {
            Row {
                Btn(Icons.Rounded.ArrowUpward, "Subir", {
                    val c = cur!!
                    cur = if (root != null && c.path == root.root.path) null else c.parentFile
                }, focusRequester = first)
                Spacer(Modifier.width(8.dp))
                Btn(Icons.Rounded.Check, "Usar esta carpeta", { choose(cur!!) }, accent = true)
                Spacer(Modifier.width(8.dp))
                Btn(Icons.Rounded.CreateNewFolder, "Crear «superFLIX» aquí", {
                    val n = File(cur!!, "superFLIX")
                    if (n.exists() || n.mkdirs()) cur = n else Toast.show("No se pudo crear la carpeta (¿falta permiso?)")
                })
            }
            Spacer(Modifier.height(12.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(4.dp)) {
            if (cur == null) {
                items(vols) { v ->
                    Row2(Icons.Rounded.SdStorage, v.label, "${v.root.path} · libre ${Fmt.size(Storage.freeLive(v.root))}",
                        focus = if (v == vols.first()) first else null) {
                        if (v.ownFolder) choose(File(v.root, "superFLIX")) else cur = v.root
                    }
                }
            } else {
                if (dirs.isEmpty()) item { Text("(sin subcarpetas)", style = T.small) }
                items(dirs, key = { it.path }) { d -> Row2(Icons.Rounded.Folder, d.name, null) { cur = d } }
            }
        }
    }
    LaunchedEffect(cur) { try { first.requestFocus() } catch (_: Exception) { } }
}

@Composable
private fun Row2(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String?, focus: FocusRequester? = null, onClick: () -> Unit) {
    TvCard(onClick = onClick, modifier = Modifier.fillMaxWidth().height(if (sub != null) 58.dp else 46.dp), focusScale = 1.02f, glow = false, focusRequester = focus) { _ ->
        Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = C.accent)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, style = T.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (sub != null) Text(sub, style = T.small, maxLines = 1)
            }
        }
    }
}

/** Clave de TMDB para las carátulas y sinopsis. */
@Composable
private fun TmdbSection() {
    val ctx = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val has = App.prefs.tmdbKey.isNotBlank()
    Section("Carátulas (TMDB)", "Carátulas, fondos y sinopsis en castellano de themoviedb.org. Gratis para uso personal.")
    Text(if (has) "✓ Clave guardada (…${App.prefs.tmdbKey.takeLast(4)})" else "✗ Sin clave: se usan las carátulas de tus carpetas (poster.jpg)", style = T.title)
    Spacer(Modifier.height(8.dp))
    Text("Lo más cómodo: en Torrents escanea el QR con el móvil y pega allí la clave. O escríbela aquí:", style = T.small)
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.text.BasicTextField(
            value = text, onValueChange = { text = it.trim() }, singleLine = true,
            textStyle = T.title.copy(color = C.text), cursorBrush = androidx.compose.ui.graphics.SolidColor(C.accent),
            modifier = Modifier.width(420.dp).height(42.dp).clip(RoundedCornerShape(10.dp)).background(C.panel)
                .border(if (focused) 3.dp else 1.dp, if (focused) C.accent else C.border, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .onFocusChanged { focused = it.isFocused }.then(dpadEscape()),
        )
        Spacer(Modifier.width(8.dp))
        Btn(null, "Pegar", {
            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.let { text = it }
        })
        Spacer(Modifier.width(8.dp))
        Btn(null, "Probar y guardar", {
            val k = text
            msg = "Comprobando…"
            scope.launch {
                val err = com.superflix.app.data.Tmdb.check(k)
                if (err == null) {
                    App.prefs.changeTmdbKey(k); text = ""; msg = "✓ Clave correcta. Buscando carátulas…"
                    com.superflix.app.data.Tmdb.refreshAll()
                } else msg = err
            }
        }, accent = true, enabled = text.length >= 20)
        if (has) {
            Spacer(Modifier.width(8.dp))
            Btn(null, "Quitar", { App.prefs.changeTmdbKey(""); msg = "Clave quitada" })
        }
    }
    if (msg.isNotEmpty()) { Spacer(Modifier.height(6.dp)); Text(msg, style = T.small) }
    Spacer(Modifier.height(6.dp))
    Text("Datos e imágenes de TMDB. Esta app usa la API de TMDB, pero TMDB no la avala ni la certifica.", style = T.small.copy(color = C.dim))
}
