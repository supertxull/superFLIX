package com.superflix.app.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

data class ResumeItem(val uri: String, val title: String, val position: Long, val duration: Long, val time: Long)

/** Preferencias persistentes, expuestas como estado observable para Compose. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("supertv", Context.MODE_PRIVATE)

    var favorites by mutableStateOf(sp.getStringSet("favs", emptySet())!!.toSet()); private set
    var radioFavorites by mutableStateOf(sp.getStringSet("rfavs", emptySet())!!.toSet()); private set
    var recents by mutableStateOf(readList("recents")); private set
    var radioRecents by mutableStateOf(readList("rrecents")); private set
    var disabledSources by mutableStateOf(sp.getStringSet("disabled", emptySet())!!.toSet()); private set
    var customLists by mutableStateOf(readList("custom")); private set
    var hiddenChannels by mutableStateOf(sp.getStringSet("hidden", emptySet())!!.toSet()); private set
    var dead by mutableStateOf(readMap("dead")); private set
    var resume by mutableStateOf(readResume()); private set

    var hideDead by mutableStateOf(sp.getBoolean("hideDead", true)); private set
    var startLast by mutableStateOf(sp.getBoolean("startLast", false)); private set
    var asHome by mutableStateOf(sp.getBoolean("asHome", false)); private set
    var pinHash by mutableStateOf(sp.getString("pin", null)); private set
    var adultEnabled by mutableStateOf(sp.getBoolean("adult", false)); private set
    var lockedCategories by mutableStateOf(sp.getStringSet("locked", setOf(Cat.ADULT))!!.toSet()); private set

    var lastChannel: String?
        get() = sp.getString("lastChannel", null)
        set(v) = sp.edit().putString("lastChannel", v).apply()
    var lastHealthCheck: Long
        get() = sp.getLong("lastHealth", 0)
        set(v) = sp.edit().putLong("lastHealth", v).apply()
    var lastUpdateCheck: Long
        get() = sp.getLong("lastUpd", 0)
        set(v) = sp.edit().putLong("lastUpd", v).apply()

    fun toggleFavorite(id: String) {
        favorites = if (id in favorites) favorites - id else favorites + id
        sp.edit().putStringSet("favs", favorites).apply()
    }

    fun toggleRadioFavorite(id: String) {
        radioFavorites = if (id in radioFavorites) radioFavorites - id else radioFavorites + id
        sp.edit().putStringSet("rfavs", radioFavorites).apply()
    }

    fun pushRecent(id: String) {
        recents = (listOf(id) + recents.filter { it != id }).take(24)
        writeList("recents", recents)
        lastChannel = id
    }

    fun pushRadioRecent(id: String) {
        radioRecents = (listOf(id) + radioRecents.filter { it != id }).take(24)
        writeList("rrecents", radioRecents)
    }

    fun setSourceEnabled(id: String, enabled: Boolean) {
        disabledSources = if (enabled) disabledSources - id else disabledSources + id
        sp.edit().putStringSet("disabled", disabledSources).apply()
    }

    fun addCustomList(url: String) {
        if (url.isBlank() || url in customLists) return
        customLists = customLists + url.trim()
        writeList("custom", customLists)
    }

    /** Borra "Recientes" (TV y radio), "Seguir viendo" y el último canal. */
    fun clearHistory() {
        recents = emptyList(); radioRecents = emptyList(); resume = emptyList()
        sp.edit().remove("recents").remove("rrecents").remove("resume").remove("lastChannel").apply()
    }

    fun replaceCustomLists(urls: List<String>) {
        customLists = urls
        writeList("custom", customLists)
    }

    fun removeCustomList(url: String) {
        customLists = customLists - url
        writeList("custom", customLists)
    }

    fun toggleHidden(id: String) {
        hiddenChannels = if (id in hiddenChannels) hiddenChannels - id else hiddenChannels + id
        sp.edit().putStringSet("hidden", hiddenChannels).apply()
    }

    fun setDead(updates: Map<String, Boolean>, replace: Boolean = false) {
        val m = if (replace) updates else dead + updates
        dead = m
        val o = JSONObject(); m.forEach { (k, v) -> o.put(k, v) }
        sp.edit().putString("dead", o.toString()).apply()
    }

    fun isDead(id: String) = dead[id] == true

    fun changePin(hash: String?) { pinHash = hash; sp.edit().putString("pin", hash).apply() }
    fun changeAdult(v: Boolean) { adultEnabled = v; sp.edit().putBoolean("adult", v).apply() }
    fun toggleLocked(cat: String) {
        lockedCategories = if (cat in lockedCategories) lockedCategories - cat else lockedCategories + cat
        sp.edit().putStringSet("locked", lockedCategories).apply()
    }
    /** Una categoría está bloqueada si tiene PIN y no se ha desbloqueado en esta sesión. Adultos siempre exige PIN. */
    fun isLocked(cat: String, unlocked: Boolean): Boolean =
        !unlocked && (cat == Cat.ADULT || (pinHash != null && cat in lockedCategories))

    fun changeHideDead(v: Boolean) { hideDead = v; sp.edit().putBoolean("hideDead", v).apply() }
    fun changeStartLast(v: Boolean) { startLast = v; sp.edit().putBoolean("startLast", v).apply() }
    fun changeAsHome(v: Boolean) { asHome = v; sp.edit().putBoolean("asHome", v).apply() }

    fun saveResume(uri: String, title: String, pos: Long, dur: Long) {
        val finished = dur > 0 && pos > dur - 90_000
        val list = resume.filter { it.uri != uri }.toMutableList()
        if (!finished && pos > 30_000) list.add(0, ResumeItem(uri, title, pos, dur, System.currentTimeMillis()))
        resume = list.take(40)
        val a = JSONArray()
        resume.forEach { a.put(JSONObject().put("u", it.uri).put("t", it.title).put("p", it.position).put("d", it.duration).put("w", it.time)) }
        sp.edit().putString("resume", a.toString()).apply()
    }

    fun resumeFor(uri: String): Long = resume.firstOrNull { it.uri == uri }?.position ?: 0L

    private fun readResume(): List<ResumeItem> = try {
        val a = JSONArray(sp.getString("resume", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); ResumeItem(o.getString("u"), o.optString("t"), o.optLong("p"), o.optLong("d"), o.optLong("w")) }
    } catch (e: Exception) { emptyList() }

    private fun readList(key: String): List<String> = try {
        val a = JSONArray(sp.getString(key, "[]")); (0 until a.length()).map { a.getString(it) }
    } catch (e: Exception) { emptyList() }

    private fun writeList(key: String, l: List<String>) {
        val a = JSONArray(); l.forEach { a.put(it) }
        sp.edit().putString(key, a.toString()).apply()
    }

    private fun readMap(key: String): Map<String, Boolean> = try {
        val o = JSONObject(sp.getString(key, "{}")!!)
        o.keys().asSequence().associateWith { o.optBoolean(it) }
    } catch (e: Exception) { emptyMap() }
}
