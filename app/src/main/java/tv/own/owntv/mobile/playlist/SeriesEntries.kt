package tv.own.owntv.mobile.playlist

/**
 * Finds the episodes in a playlist that does not say which entries are series. Core files an entry under
 * Series only when it carries `tvg-type="series"`; without it, every episode ending in `.mp4` became a film
 * of its own.
 *
 * Core's `M3uEntry` passes its name and type through [resolve] as it is built (see `SeriesEntriesTransform`
 * in app/build.gradle.kts), so every source is read this way on every refresh: links, files and phone uploads.
 * A name core can already split is left as the playlist wrote it, marks and all; the others are rewritten as
 * "Show S01E02", which is what core splits.
 */
object SeriesEntries {

    private const val EPISODE = """(?:epis[oó]dio|episode|cap[ií]tulo|ep)"""
    private const val START = """(?<![\p{L}\p{N}])"""

    /** The three forms core splits by itself, copied from its `M3uSyncer`. */
    private val core = listOf(
        Regex("""(?i)\bS(\d{1,4})\s*[.\-_ ]?\s*E(\d{1,4})\b"""),
        Regex("""(?i)\bSeason\s*(\d{1,4})\s*[.,:\-_ ]*\s*(?:Episode|Ep\.?)\s*(\d{1,4})\b"""),
        Regex("""(?i)\b(\d{1,2})x(\d{1,3})\b"""),
    )

    /** Season and episode together: no film is named like this. */
    private val both = listOf(
        Regex("""(?i)$START[ST](\d{1,4})\s*[-._:|]?\s*EP?\.?\s*(\d{1,4})(?!\d)"""),
        Regex("""(?i)$START(\d{1,2})x(\d{1,3})(?![\p{L}\p{N}])"""),
        Regex("""(?i)$START(?:temporada|season|temp)\.?\s*(\d{1,4})[^\p{L}\p{N}]+$EPISODE\.?\s*(\d{1,4})(?!\d)"""),
        Regex("""(?i)$START(\d{1,2})\s*[ªa]?\s*temporada[^\p{L}\p{N}]+$EPISODE\.?\s*(\d{1,4})(?!\d)"""),
    )

    /** An episode alone, as in "Naruto EP 15": a film may say it too, so the entry must point to a series. */
    private val episodeOnly = Regex("""(?i)$START(?:$EPISODE\.?\s*|E(?=\d{2}))(\d{1,4})(?!\d)""")
    private val lastNumber = Regex("""[\s\-–#]+(\d{1,3})\s*$""")
    private val season = Regex("""(?i)$START(?:(?:temporada|season|temp)\.?\s*(\d{1,2})(?!\d)|(\d{1,2})\s*[ªa]?\s*temporada)""")

    private val seriesGroup = Regex("""(?i)$START(?:s[ée]ries?|animes?|novelas?|doramas?|desenhos?|temporadas?)(?!\p{L})""")
    private val seriesPrefix = Regex("""(?i)^\s*(?:s[ée]ries?|animes?|novelas?|doramas?|desenhos?)\s*[|:\-–]\s*""")
    private val liveUrl = Regex("""(?i)/live/|\.ts(?:$|[?#|])|^(?:rtmp|rtsp|rtp|udp):""")
    private val spaces = Regex("""\s+""")
    private val edges = charArrayOf(' ', '\t', '-', '–', '—', '_', '|', ':', '.', ',', '•', '(', '[')

    /** The name and the `tvg-type` the entry should have, in this order: its own when it is no episode. */
    @JvmStatic
    fun resolve(name: String, url: String, group: String?, type: String?, tvgType: String?): Array<String?> {
        val own = arrayOf<String?>(name, tvgType)
        val tag = (tvgType ?: type)?.trim()?.lowercase()
        val series = tag == "series" || type?.trim()?.lowercase() == "series"
        // Channels are most of many lists: they leave before any pattern runs.
        if (tag == "live" || name.none { it.isDigit() } || (tag == null && liveUrl.containsMatchIn(url))) return own
        val found = find(name, url, group, tag, series) ?: return own
        return arrayOf(found, if (type?.trim()?.lowercase() == "series") tvgType else "series")
    }

    /** The name core can split, or null when this is no episode or its show has no name. */
    private fun find(name: String, url: String, group: String?, tag: String?, series: Boolean): String? {
        if (core.any { p -> p.find(name)?.let { name.substring(0, it.range.first).trim(*edges).isNotEmpty() } == true }) return name

        val match = both.firstNotNullOfOrNull { it.find(name) }
        if (match != null) return rewritten(name, match, match.groupValues[1].toInt(), match.groupValues[2].toInt(), group)

        val seriesUrl = url.contains("/series/", ignoreCase = true)
        if (!series && (tag != null || !(seriesUrl || group != null && seriesGroup.containsMatchIn(group)))) return null
        val single = episodeOnly.find(name) ?: (if (series || seriesUrl) lastNumber.find(name) else null) ?: return null
        val inSeason = season.find(name.substring(0, single.range.first)) ?: group?.let { season.find(it) }
        val number = inSeason?.let { it.groupValues[1].ifEmpty { it.groupValues[2] }.toInt() } ?: 1
        return rewritten(name, single, number, single.groupValues[1].toInt(), group)
    }

    private fun rewritten(name: String, match: MatchResult, seasonNumber: Int, episode: Int, group: String?): String? {
        var rest = name.substring(match.range.last + 1)
        var show = showOf(name.substring(0, match.range.first))
        if (show.isEmpty()) {
            // "S01E01" under the show's own group, or "S01E01 - Show" under a genre.
            val genre = group.isNullOrBlank() || seriesGroup.containsMatchIn(group)
            val after = showOf(rest)
            if (genre && after.any { it.isLetter() }) {
                show = after
                rest = ""
            } else {
                show = showOf(group.orEmpty().replace(seriesPrefix, ""))
            }
        }
        if (show.isEmpty()) return null
        val code = "S${seasonNumber.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
        // "S01E01E02": core wants the first number to end there.
        val gap = if (rest.firstOrNull()?.isLetterOrDigit() == true) " " else ""
        return "$show $code$gap$rest".trim()
    }

    private fun showOf(text: String): String =
        text.replace(season, " ").trim(*edges).replace(spaces, " ")
}
