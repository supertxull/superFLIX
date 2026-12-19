package com.superflix.app.tv.data

import java.text.Normalizer

data class StreamRef(
    val url: String,
    val sourceId: String,
    val userAgent: String? = null,
    val referer: String? = null,
)

data class Channel(
    val id: String,
    val name: String,
    val logo: String?,
    val category: String,
    val group: String,
    val tvgId: String?,
    val streams: List<StreamRef>,
    val sourceId: String,
    val number: Int = 0,
    val isRadio: Boolean = false,
    val tags: String = "",
    val country: String = "",
) {
    val sources: List<String> get() = streams.map { it.sourceId }.distinct()
}

data class Source(
    val id: String,
    val name: String,
    val short: String,
    val url: String,
    val epg: String,
    val priority: Int,
    val enabled: Boolean,
    val spain: Boolean,
    val mirrors: List<String> = emptyList(),
    val adult: Boolean = false,
    val category: String? = null,
)

data class Programme(val start: Long, val stop: Long, val title: String, val desc: String?)

data class SourceStatus(val count: Int, val ok: Boolean, val message: String, val time: Long)

object Cat {
    const val FAVS = "★ Favoritos"
    const val FAVS_MUSIC = "★ Favoritos de música"
    const val RECENT = "Recientes"
    const val ALL = "Todos los canales"
    const val GENERAL = "Generalistas"
    const val NEWS = "Noticias"
    const val SPORTS = "Deportes"
    const val MOVIES = "Cine"
    const val SERIES = "Series"
    const val ENTERTAINMENT = "Entretenimiento"
    const val KIDS = "Infantil"
    const val DOCS = "Documentales y estilo de vida"
    const val MUSIC = "Música"
    const val REGIONAL = "Autonómicas y locales"
    const val INTL = "Internacional"
    const val HISPANIC = "Mundo hispano"
    const val ADULT = "Adultos"

    val ORDER = listOf(GENERAL, NEWS, SPORTS, MOVIES, SERIES, ENTERTAINMENT, KIDS, DOCS, MUSIC, REGIONAL, INTL, HISPANIC, ADULT)

    private data class Rule(val cat: String, val words: List<String>)

    private val rules = listOf(
        Rule(MUSIC, listOf("music", "musica", "musical", "videoclip", "hits", "clubbing", "vevo", "karaoke", "los40", "cadena 100", "flaix", "stingray", "trace ", "mtv hits", "mtv live", "mtv 80", "mtv 90", "that's 80", "that's 90", "thats 80", "that's rock", "metal rocks", "reggaeton", "salsa", "flamenco", "dance", "radio tv")),
        Rule(NEWS, listOf("noticia", "informativ", "news", "24h", "24 h", "actualidad", "euronews", "cnn", "telediario", "parlamento")),
        Rule(SPORTS, listOf("deport", "sport", "futbol", "football", "motor", "tenis", "golf", "fight", "lucha", "boxeo", "real madrid", "barca", "nba", "red bull", "outdoor", "surf", "esport")),
        Rule(KIDS, listOf("infantil", "kids", "nino", "anime", "animacion", "animation", "dibujos", "clan", "boing", "cartoon", "junior", "peques", "toon", "pocoyo", "teletubbies", "family")),
        Rule(MOVIES, listOf("cine", "pelicul", "movie", "film", "western", "accion -", "rakuten")),
        Rule(SERIES, listOf("series", "serie", "novela", "sitcom", "drama", "telenovela")),
        Rule(DOCS, listOf("document", "cultura", "natur", "historia", "history", "viaje", "travel", "ciencia", "science", "educa", "lifestyle", "cocina", "food", "chef", "hogar", "home", "animal", "planeta", "discovery")),
        Rule(REGIONAL, listOf("auton", "regional", "local", "comunidad")),
        Rule(INTL, listOf("internacional", "international", "extranjer")),
        Rule(GENERAL, listOf("generalist", "general", "tdt", "nacional")),
        Rule(ENTERTAINMENT, listOf("entreten", "reality", "comedia", "comedy", "humor", "crimen", "crime", "misterio", "mystery", "policia", "entertainment", "nuevo en", "mtv", "concurso", "game show", "religio")),
    )

    fun classify(group: String, name: String, spainSource: Boolean): String {
        val g = norm(group)
        val n = norm(name)
        for (r in rules) if (r.words.any { g.contains(it) }) return r.cat
        // Grupos de nombre de país o región -> según fuente
        for (r in rules) if (r.cat != GENERAL && r.cat != ENTERTAINMENT && r.words.any { n.contains(it) }) return r.cat
        return if (spainSource) ENTERTAINMENT else HISPANIC
    }

    fun norm(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    fun isAdult(group: String, name: String): Boolean {
        val s = norm("$group $name")
        if (s.contains("adult swim")) return false // dibujos animados, no es contenido para adultos
        return s.contains("xxx") || s.contains("+18") || s.contains("porn") || s.contains("erotic") ||
            Regex("\\badult(o|os|a|as|s)?\\b").containsMatchIn(s)
    }
}

fun channelKey(name: String): String {
    var s = Cat.norm(name)
    s = s.replace(Regex("\\(.*?\\)|\\[.*?\\]"), " ")
    s = s.replace(Regex("\\b(hd|fhd|uhd|4k|sd|720p|1080p|480p|576p|geo|backup)\\b"), " ")
    s = s.replace(Regex("[^a-z0-9]+"), "")
    return s.ifBlank { Cat.norm(name) }
}
