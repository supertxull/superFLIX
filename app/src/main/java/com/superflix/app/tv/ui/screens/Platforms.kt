package com.superflix.app.tv.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.superflix.app.tv.App
import com.superflix.app.tv.ui.Nav
import com.superflix.app.tv.ui.components.SectionTitle
import com.superflix.app.tv.ui.components.Toast
import com.superflix.app.tv.ui.components.TvCard
import com.superflix.app.tv.ui.theme.C
import com.superflix.app.tv.ui.theme.Display
import com.superflix.app.tv.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AppEntry(val pkg: String, val label: String, val banner: ImageBitmap?, val icon: ImageBitmap?)

/** Apps de streaming conocidas: se colocan las primeras si están instaladas. */
private val preferred = listOf(
    "plex", "pluto", "samsung", "rtve", "atres", "mitele", "rakuten", "tivify", "youtube", "netflix", "prime", "disney",
    "max", "movistar", "filmin", "dazn", "spotify", "kodi", "jellyfin", "twitch", "smarttube",
)

private val brandColors = mapOf(
    "tdt" to listOf(Color(0xFF0B5FFF), Color(0xFF0A1C4A)),
    "pluto" to listOf(Color(0xFFFFE600), Color(0xFF2B2B00)),
    "samsung" to listOf(Color(0xFF1428A0), Color(0xFF0A1240)),
    "plex" to listOf(Color(0xFFE5A00D), Color(0xFF2A1E04)),
    "iptvorg" to listOf(Color(0xFF13C29A), Color(0xFF06302A)),
    "rakuten" to listOf(Color(0xFFBF0000), Color(0xFF2A0505)),
)

suspend fun loadApps(ctx: Context): List<AppEntry> = withContext(Dispatchers.IO) {
    val pm = ctx.packageManager
    val seen = LinkedHashMap<String, AppEntry>()
    listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER).forEach { cat ->
        val list = try { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(cat), 0) } catch (e: Exception) { emptyList() }
        list.forEach { ri ->
            val pkg = ri.activityInfo.packageName
            if (pkg == ctx.packageName || seen.containsKey(pkg)) return@forEach
            val banner = try { (ri.activityInfo.loadBanner(pm) ?: ri.activityInfo.applicationInfo.loadBanner(pm))?.toBitmap(320, 180)?.asImageBitmap() } catch (e: Exception) { null }
            val icon = try { ri.loadIcon(pm)?.toBitmap(128, 128)?.asImageBitmap() } catch (e: Exception) { null }
            seen[pkg] = AppEntry(pkg, ri.loadLabel(pm).toString(), banner, icon)
        }
    }
    seen.values.sortedWith(compareBy({ a ->
        val n = (a.label + a.pkg).lowercase()
        preferred.indexOfFirst { n.contains(it) }.let { if (it < 0) 999 else it }
    }, { it.label.lowercase() }))
}

fun launchApp(ctx: Context, pkg: String) {
    val pm = ctx.packageManager
    val i = pm.getLeanbackLaunchIntentForPackage(pkg) ?: pm.getLaunchIntentForPackage(pkg)
    try {
        if (i != null) ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else Toast.show("No se puede abrir esta app")
    } catch (e: Exception) { Toast.show("No se puede abrir esta app") }
}

private val suggestions = listOf(
    "Pluto TV" to "Pluto TV", "Plex" to "Plex", "RTVE Play" to "RTVE Play", "atresplayer" to "atresplayer",
    "Mitele" to "Mitele", "Rakuten TV" to "Rakuten TV", "Tivify" to "Tivify", "SmartTube" to "SmartTube",
)

@Composable
fun PlatformsScreen() {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppEntry>>(emptyList()) }
    LaunchedEffect(Unit) { apps = loadApps(ctx) }
    val v = App.channels.visible()

    LazyColumn(contentPadding = PaddingValues(start = 36.dp, end = 36.dp, top = 10.dp, bottom = 60.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item("intro") {
            Column {
                Text("Plataformas gratuitas", style = T.h1)
                Text("Todos sus canales en directo están ya dentro de superFLIX, ordenados por temas y con fuentes de reserva. Abajo tienes tus apps para el contenido a la carta.", style = T.body, modifier = Modifier.width(760.dp))
            }
        }
        item("sources") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                items(App.channels.sources, key = { it.id }) { s ->
                    val n = v.count { s.id in it.sources }
                    val colors = brandColors[s.id] ?: listOf(C.accentDeep, C.panel)
                    TvCard(onClick = { Nav.showLive("src:${s.id}") }, modifier = Modifier.width(230.dp).height(130.dp), shape = RoundedCornerShape(18.dp)) { f ->
                        Box(Modifier.fillMaxSize().background(Brush.linearGradient(colors)))
                        Column(Modifier.padding(18.dp)) {
                            Text(s.name, style = T.h1.copy(fontSize = 24.sp, fontFamily = Display), maxLines = 2)
                            Spacer(Modifier.weight(1f))
                            Text(if (n > 0) "$n canales en directo" else "Desactivada o sin conexión", style = T.title.copy(color = if (f) C.text else C.muted))
                        }
                    }
                }
            }
        }
        item("apps") {
            Column {
                SectionTitle("Tus aplicaciones", "${apps.size}")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    items(apps, key = { it.pkg }) { a ->
                        TvCard(onClick = { launchApp(ctx, a.pkg) }, modifier = Modifier.width(192.dp).height(108.dp), shape = RoundedCornerShape(14.dp)) { f ->
                            if (a.banner != null) Image(a.banner, a.label, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            else Row(Modifier.fillMaxSize().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (a.icon != null) Image(a.icon, null, modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)))
                                Spacer(Modifier.width(12.dp))
                                Text(a.label, style = T.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            if (f) Text(a.label, style = T.small.copy(color = C.text), maxLines = 1,
                                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(C.scrim).padding(horizontal = 10.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }
        val missing = suggestions.filter { (k, _) -> apps.none { (it.label + it.pkg).lowercase().contains(k.lowercase().substringBefore(' ')) } }
        if (missing.isNotEmpty()) item("suggest") {
            Column {
                SectionTitle("Para el catálogo a la carta, instala también", "abre la tienda")
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp)) {
                    items(missing, key = { it.first }) { (name, q) ->
                        TvCard(onClick = {
                            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                            catch (e: Exception) { Toast.show("Busca «$name» en tu tienda de apps") }
                        }, modifier = Modifier.height(48.dp), shape = RoundedCornerShape(24.dp), glow = false) { f ->
                            Text("+ $name", style = T.title.copy(color = if (f) C.accent else C.text), modifier = Modifier.align(Alignment.Center).padding(horizontal = 20.dp))
                        }
                    }
                }
            }
        }
    }
}
