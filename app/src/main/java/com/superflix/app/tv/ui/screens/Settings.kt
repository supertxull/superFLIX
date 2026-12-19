package com.superflix.app.tv.ui.screens

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.superflix.app.tv.App
import com.superflix.app.BuildConfig
import com.superflix.app.tv.data.Cat
import com.superflix.app.tv.ui.components.IconButtonTv
import com.superflix.app.tv.ui.components.Parental
import com.superflix.app.tv.ui.components.SectionTitle
import com.superflix.app.tv.ui.components.Toast
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val p = App.prefs
    val ch = App.channels
    var url by remember { mutableStateOf("") }
    var urlFocused by remember { mutableStateOf(false) }
    val df = SimpleDateFormat("d MMM HH:mm", Locale("es", "ES"))

    LazyColumn(contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 10.dp, bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("ioT") { SectionTitle("Mis listas propias", "escanea el QR con el móvil para añadir una lista o un canal") }
        item("io") { ListsIORow() }
        item("srcT") { SectionTitle("Fuentes de canales", "las listas se actualizan solas cada 6 horas", Modifier.padding(top = 16.dp)) }
        items(ch.sources.filter { !it.adult }, key = { it.id }) { s ->
            val on = s.id !in p.disabledSources
            val st = ch.status[s.id]
            SettingRow(
                s.name,
                when {
                    !on -> "Desactivada"
                    st == null -> "Pendiente"
                    else -> "${st.count} canales · ${st.message}" + if (st.time > 0) " · ${df.format(Date(st.time))}" else ""
                },
                on,
                onClick = { p.setSourceEnabled(s.id, !on); App.scope.launch { ch.load() } },
                trailing = if (s.id.startsWith("user")) ({
                    IconButtonTv(Icons.Rounded.Delete, "", onClick = {
                        p.removeCustomList(s.url)
                        if (s.url.startsWith("file:")) android.net.Uri.parse(s.url).path?.let { java.io.File(it).delete() }
                        App.scope.launch { ch.load(true) }
                    })
                }) else null,
            )
        }
        item("upd2") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                IconButtonTv(Icons.Rounded.Refresh, if (ch.loading) "Actualizando…" else "Actualizar listas ahora", onClick = {
                    App.scope.launch { ch.load(true); App.radio.load(true); App.epg.load(ch.epgUrls, ch.channels) }
                })
            }
        }

        item("hT") { SectionTitle("Calidad de los canales", null, Modifier.padding(top = 16.dp)) }
        item("h1") {
            val h = App.health
            SettingRow(
                "Comprobar ahora qué canales funcionan",
                if (h.running) "Comprobando ${h.progress.first} de ${h.progress.second}…"
                else "Última comprobación: " + (if (p.lastHealthCheck > 0) df.format(Date(p.lastHealthCheck)) else "nunca") + " · ${p.dead.count { it.value }} sin señal",
                null, onClick = {
                    if (!com.superflix.app.tv.data.Net.online()) Toast.show("Sin conexión a internet: no se pueden comprobar los canales")
                    else if (!h.running) App.scope.launch { h.checkAll(ch.channels) }
                },
            )
        }
        item("h2") { SettingRow("Ocultar canales sin señal", "Se vuelven a mostrar solos si recuperan la emisión", p.hideDead, onClick = { p.changeHideDead(!p.hideDead) }) }

        item("pT") { SectionTitle("Control parental", "el desbloqueo dura hasta que sales de superFLIX", Modifier.padding(top = 16.dp)) }
        item("p1") {
            SettingRow(
                if (Parental.hasPin) "Cambiar el PIN" else "Crear un PIN",
                if (Parental.hasPin) "PIN activado" else "Sin PIN: cualquiera puede ver todo el contenido",
                Parental.hasPin, onClick = { Parental.setNewPin() },
            )
        }
        if (Parental.hasPin) item("p2") {
            SettingRow("Quitar el PIN", "Desactiva también la categoría Adultos", null, onClick = {
                Parental.verify("PIN actual") {
                    p.changePin(null); p.changeAdult(false); Parental.unlocked = false
                    Toast.show("PIN eliminado"); App.scope.launch { ch.load() }
                }
            })
        }
        item("p3") {
            SettingRow(
                "Mostrar la categoría Adultos",
                "Aparece en TV en directo con candado. Solo incluye canales para adultos de las listas que añadas tú.",
                p.adultEnabled && Parental.hasPin,
                onClick = {
                    if (!Parental.hasPin) Toast.show("Primero crea un PIN")
                    else Parental.verify { p.changeAdult(!p.adultEnabled); App.scope.launch { ch.load() } }
                },
            )
        }
        if (Parental.hasPin) {
            item("p4") { Text("Categorías que piden PIN:", style = T.title, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }
            items(Cat.ORDER.filter { it != Cat.ADULT }, key = { "lock$it" }) { c ->
                SettingRow(c, if (c in p.lockedCategories) "Bloqueada: se oculta en toda la app hasta introducir el PIN" else "Libre", c in p.lockedCategories,
                    onClick = { Parental.verify { p.toggleLocked(c) } })
            }
        }

        item("gT") { SectionTitle("Arranque", null, Modifier.padding(top = 16.dp)) }
        item("g1") { SettingRow("Abrir el último canal al encender", "Como una tele de toda la vida", p.startLast, onClick = { p.changeStartLast(!p.startLast) }) }
        item("g2") {
            SettingRow("Usar superFLIX como pantalla de inicio", "Al pulsar el botón Inicio del mando se abrirá superFLIX (Android te pedirá confirmarlo)", p.asHome, onClick = {
                val v = !p.asHome
                p.changeAsHome(v)
                setHomeAlias(ctx, v)
                if (v) try {
                    ctx.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    ctx.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            })
        }
        item("g3") { SettingRow("Volver a mostrar canales ocultados", "${p.hiddenChannels.size} ocultos", null, onClick = { p.hiddenChannels.forEach { p.toggleHidden(it) } }) }

        item("aT") { SectionTitle("Acerca de", null, Modifier.padding(top = 16.dp)) }
        item("a1") {
            Text(
                "superFLIX reúne canales que se emiten gratis y de forma legal en internet: TDTChannels (TDT de España y radios), " +
                    "Pluto TV, Samsung TV Plus, Plex y Rakuten TV (listas generadas por la comunidad a partir de sus servicios gratuitos), " +
                    "iptv-org (canales en español de todo el mundo) y Radio Browser. superFLIX no aloja ningún canal: si alguno cae, " +
                    "salta a otra fuente o se oculta. Las fuentes se pueden cambiar sin reinstalar desde config/sources.json en GitHub.",
                style = T.body, modifier = Modifier.width(820.dp),
            )
        }
        item("addT") { SectionTitle("Añadir una lista escribiendo su dirección", "abre el teclado; más cómodo: con el móvil y el QR", Modifier.padding(top = 16.dp)) }
        item("add") {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 16.dp)) {
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(24.dp)).background(C.panel)
                        .border(2.dp, if (urlFocused) C.accent else C.border, RoundedCornerShape(24.dp)).padding(horizontal = 18.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (url.isEmpty()) Text("Añadir tu propia lista M3U: escribe aquí su dirección (http…)", style = T.body.copy(color = C.dim))
                    BasicTextField(
                        url, { url = it }, singleLine = true, textStyle = T.title, cursorBrush = SolidColor(C.accent),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { }),
                        modifier = Modifier.fillMaxWidth().onFocusChanged { urlFocused = it.isFocused }.then(com.superflix.app.tv.ui.components.dpadEscape()),
                    )
                }
                Spacer(Modifier.width(10.dp))
                IconButtonTv(Icons.Rounded.Add, "Añadir", onClick = {
                    if (url.startsWith("http")) { p.addCustomList(url); url = ""; Toast.show("Lista añadida, cargando…"); App.scope.launch { ch.load(true) } }
                    else Toast.show("La dirección debe empezar por http")
                })
            }
        }
    }
}

fun setHomeAlias(ctx: Context, enabled: Boolean) {
    ctx.packageManager.setComponentEnabledSetting(
        ComponentName(ctx, "com.superflix.app.tv.HomeAlias"),
        if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
        PackageManager.DONT_KILL_APP,
    )
}

@Composable
fun SettingRow(title: String, subtitle: String, checked: Boolean?, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TvCard(onClick = onClick, modifier = Modifier.weight(1f).height(64.dp), shape = RoundedCornerShape(14.dp), focusScale = 1.015f, glow = false) { f ->
            Row(Modifier.fillMaxSize().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = T.title)
                    Text(subtitle, style = T.small.copy(fontSize = 12.sp, color = if (f) C.muted else C.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (checked != null) Switch(checked)
            }
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

@Composable
private fun Switch(on: Boolean) {
    Box(Modifier.width(46.dp).height(26.dp).clip(RoundedCornerShape(13.dp)).background(if (on) C.accent else C.border).padding(3.dp)) {
        Box(Modifier.size(20.dp).align(if (on) Alignment.CenterEnd else Alignment.CenterStart).clip(CircleShape).background(if (on) C.bg else Color(0xFFDDE3EC)))
    }
}

@androidx.compose.runtime.Composable
private fun ListsIORow() {
    val ctx = LocalContext.current
    val ch = App.channels
    fun afterImport(n: Int) {
        Toast.show(if (n > 0) "$n lista(s) importada(s), cargando canales…" else "No he encontrado listas nuevas en el archivo")
        if (n > 0) App.scope.launch { ch.load(true) }
    }
    val getContent = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) try { afterImport(com.superflix.app.tv.data.ListsIO.importText(ctx, com.superflix.app.tv.data.ListsIO.readUri(ctx, uri))) } catch (e: Exception) { Toast.show("No se pudo leer el archivo") }
    }
    val open = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) try { afterImport(com.superflix.app.tv.data.ListsIO.importText(ctx, com.superflix.app.tv.data.ListsIO.readUri(ctx, uri))) } catch (e: Exception) { Toast.show("No se pudo leer el archivo") }
    }
    val create = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) try { com.superflix.app.tv.data.ListsIO.writeUri(ctx, uri); Toast.show("Listas exportadas") } catch (e: Exception) { Toast.show("No se pudo guardar el archivo") }
    }
    Column(Modifier.padding(top = 6.dp)) {
        // QR para añadir listas o canales desde el móvil (la misma página que las descargas)
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
            if (com.superflix.app.engine.PhoneServer.running) {
                com.superflix.app.ui.QrImage(com.superflix.app.engine.PhoneServer.link, 170.dp)
                Spacer(Modifier.width(18.dp))
                Column(Modifier.width(380.dp)) {
                    Text("Escanea con el móvil para añadir una lista (M3U) o un canal suelto, pegando su dirección.", style = T.body.copy(color = C.text))
                    Spacer(Modifier.height(10.dp))
                    IconButtonTv(Icons.Rounded.PhoneAndroid, "Manual", onClick = { com.superflix.app.engine.PhoneServer.showManual = true })
                }
            } else Text("La TV Box no está conectada a la red: no se puede usar el móvil.", style = T.body)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            IconButtonTv(Icons.Rounded.FileOpen, "Importar archivo", onClick = {
                try { open.launch(arrayOf("text/*", "audio/x-mpegurl", "application/vnd.apple.mpegurl", "application/octet-stream", "*/*")) }
                catch (e: Exception) {
                    try { getContent.launch("*/*") } catch (e2: Exception) { Toast.show("Esta TV Box no tiene selector de archivos: añádelas desde el móvil con el QR") }
                }
            })
            IconButtonTv(Icons.Rounded.Save, "Exportar archivo", onClick = {
                try { create.launch(com.superflix.app.tv.data.ListsIO.FILE_NAME) }
                catch (e: Exception) {
                    Toast.show(if (com.superflix.app.tv.data.ListsIO.exportToDownloads(ctx)) "Guardado en Descargas/${com.superflix.app.tv.data.ListsIO.FILE_NAME}" else "No se pudo exportar")
                }
            })
        }
        Spacer(Modifier.height(10.dp))
        var confirmAt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(0L) }
        val n = App.prefs.recents.size + App.prefs.radioRecents.size + App.prefs.resume.size
        IconButtonTv(Icons.Rounded.DeleteSweep, if (System.currentTimeMillis() - confirmAt < 4000) "Pulsa otra vez para confirmar" else "Limpiar historial ($n)", onClick = {
            if (n == 0) Toast.show("El historial ya está vacío")
            else if (System.currentTimeMillis() - confirmAt < 4000) { App.prefs.clearHistory(); confirmAt = 0L; Toast.show("Historial limpio: recientes y seguir viendo borrados") }
            else { confirmAt = System.currentTimeMillis(); Toast.show("Pulsa otra vez para limpiar el historial") }
        })
    }
}
