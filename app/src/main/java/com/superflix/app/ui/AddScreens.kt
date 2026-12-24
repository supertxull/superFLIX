package com.superflix.app.ui

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.superflix.app.App
import com.superflix.app.data.Fmt
import com.superflix.app.data.PState
import com.superflix.app.data.Storage
import com.superflix.app.engine.PhoneServer
import java.io.File

/** Pegar un enlace magnet en la tele. */
@Composable
fun AddScreen() {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val fr = remember { FocusRequester() }
    val go = {
        val id = App.engine.addMagnet(text)
        if (id != null) Nav.replace(Screen.Pick(id))
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 60.dp, vertical = 36.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn(Icons.Rounded.ArrowBack, "", { Nav.back() })
            Spacer(Modifier.width(16.dp))
            Text("Añadir enlace magnet", style = T.h1)
        }
        Spacer(Modifier.height(24.dp))
        Text("Escribe o pega el enlace (empieza por «magnet:?»). Con el mando es incómodo: mejor escanea el QR de la pantalla de inicio con el móvil.", style = T.body)
        Spacer(Modifier.height(14.dp))
        BasicTextField(
            value = text, onValueChange = { text = it },
            textStyle = T.title.copy(color = C.text), cursorBrush = SolidColor(C.accent),
            modifier = Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.dp)).background(C.panel)
                .border(if (focused) 3.dp else 1.dp, if (focused) C.accent else C.border, RoundedCornerShape(12.dp))
                .padding(14.dp).focusRequester(fr).onFocusChanged { focused = it.isFocused }.then(dpadEscape()),
        )
        Spacer(Modifier.height(16.dp))
        Row {
            Btn(Icons.Rounded.ContentPaste, "Pegar", {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val t = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()
                if (t.isNullOrBlank()) Toast.show("El portapapeles está vacío") else text = t
            })
            Spacer(Modifier.width(10.dp))
            Btn(Icons.Rounded.Download, "Añadir", go, accent = true, enabled = text.isNotBlank())
        }
    }
    LaunchedEffect(Unit) { try { fr.requestFocus() } catch (_: Exception) { } }
}

/** Elegir qué archivos del torrent descargar. */
@Composable
fun PickScreen(id: Int) {
    val ctx = LocalContext.current
    val e = App.engine
    val p = e.pending.firstOrNull { it.id == id }
    val back = remember { FocusRequester() }
    if (p == null) {
        // Ya confirmado (por ejemplo desde el móvil) o cancelado
        LaunchedEffect(Unit) { Nav.back() }
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 50.dp, vertical = 28.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Btn(Icons.Rounded.ArrowBack, "", { Nav.back() }, focusRequester = back)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Elige qué descargar", style = T.h1)
                Text(p.name.ifBlank { p.label }, style = T.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(18.dp))
        when (p.state) {
            PState.RESOLVING -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = C.accent, modifier = Modifier.width(28.dp).height(28.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(14.dp))
                    Text("Obteniendo la lista de archivos… Puede tardar hasta 3 minutos si hay pocas fuentes. Puedes volver atrás: te avisará en la lista.", style = T.body)
                }
                LaunchedEffect(Unit) { try { back.requestFocus() } catch (_: Exception) { } }
            }
            PState.ERROR -> {
                Banner(p.error ?: "Error", C.live)
                Spacer(Modifier.height(14.dp))
                Row {
                    if (p.source.isNotEmpty()) { Btn(Icons.Rounded.Refresh, "Reintentar", { e.retry(id) }, accent = true); Spacer(Modifier.width(8.dp)) }
                    Btn(null, "Quitar", { e.cancelPending(id); Nav.back() })
                }
                LaunchedEffect(Unit) { try { back.requestFocus() } catch (_: Exception) { } }
            }
            PState.READY -> PickReady(id, ctx)
        }
    }
}

@Composable
private fun PickReady(id: Int, ctx: Context) {
    val e = App.engine
    val p = e.pending.firstOrNull { it.id == id } ?: return
    var sel by remember(id) { mutableStateOf(p.files.filter { it.selected }.map { it.index }.toSet()) }
    var auto by remember(id) { mutableStateOf(false) }
    val dir = File(App.prefs.saveDir)
    val total = p.files.filter { it.index in sel }.sumOf { it.size }
    val free = Storage.freeLive(dir)
    val fat = remember(App.prefs.saveDir) { Storage.isFat32(ctx, dir) }
    val tooBig = fat && p.files.any { it.index in sel && it.size > Storage.FAT_LIMIT }
    val startBtn = remember { FocusRequester() }
    var direct by remember(id) { mutableStateOf(!App.prefs.stagedDefault) }
    val ctxL = LocalContext.current
    val lib by androidx.compose.runtime.produceState(dir) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Storage.libraryDir(ctxL) } }
    var busy by remember(id) { mutableStateOf(false) }
    val internalFree = remember { Storage.free(Storage.stagingDir(ctxL)) }
    val fits = internalFree > total + 1024L * 1024 * 1024

    Row(Modifier.fillMaxSize()) {
        // Lista de archivos
        Column(Modifier.weight(1f)) {
            Row {
                Btn(null, "Todos", { sel = p.files.map { it.index }.toSet() })
                Spacer(Modifier.width(8.dp))
                Btn(null, "Solo vídeos", { sel = p.files.filter { it.isVideo }.map { it.index }.toSet() })
                Spacer(Modifier.width(8.dp))
                Btn(null, "Ninguno", { sel = emptySet() })
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
                items(p.files, key = { it.index }) { f ->
                    Check(f.index in sel, f.path, { v -> sel = if (v) sel + f.index else sel - f.index }, Modifier.fillMaxWidth(),
                        sub = Fmt.size(f.size) + (if (f.isVideo) " · vídeo" else "") + (if (fat && f.size > Storage.FAT_LIMIT) " · ⚠ no cabe en FAT32" else ""))
                }
            }
        }
        Spacer(Modifier.width(24.dp))
        // Resumen y botón de empezar
        Column(Modifier.width(380.dp)) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.panel).padding(14.dp)) {
                Column {
                    Text("${sel.size} de ${p.files.size} archivos · ${Fmt.size(total)}", style = T.title)
                    Text("Memoria interna: ${Fmt.size(internalFree)} libres · Disco: ${Fmt.size(free)} libres", style = T.small)
                    Text("Destino: ${lib.path}", style = T.small.copy(color = C.text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("¿Dónde se descarga?", style = T.title)
            Spacer(Modifier.height(6.dp))
            Choice(!direct, "Memoria interna y luego al disco", if (fits) "Recomendado · el disco solo trabaja al final" else "No cabe en la memoria interna", { direct = false }, enabled = fits)
            Spacer(Modifier.height(6.dp))
            Choice(direct || !fits, "Directo al disco duro", "Para descargas muy grandes o muchos archivos", { direct = true })
            Spacer(Modifier.height(8.dp))
            if (tooBig) {
                Banner("El disco es FAT32 y hay archivos de más de 4 GB: fallarán. Elige otra carpeta o desmárcalos.", C.live)
                Spacer(Modifier.height(10.dp))
            }
            Check(auto, "Reproducir al terminar", { auto = it }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(14.dp))
            Btn(Icons.Rounded.Download, "Descargar", {
                if (!busy) {
                    busy = true
                    // Fuera del hilo de la pantalla: si el disco tarda, la app no se cuelga.
                    // Al añadirse, esta pantalla se cierra sola (la descarga deja de estar pendiente).
                    App.scope.launch {
                        val err = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { e.confirm(id, sel, auto, direct || !fits) }
                        Toast.show(err ?: "Descarga añadida")
                        busy = false
                    }
                }
            }, accent = true, enabled = sel.isNotEmpty(), focusRequester = startBtn)
            Spacer(Modifier.height(8.dp))
            Btn(null, "Cancelar", { e.cancelPending(id); Nav.back() })
        }
    }
    LaunchedEffect(id) { try { startBtn.requestFocus() } catch (_: Exception) { } }
}
