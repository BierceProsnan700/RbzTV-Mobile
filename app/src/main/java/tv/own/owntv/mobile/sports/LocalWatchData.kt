package tv.own.owntv.mobile.sports

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeLite
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sports.WatchData
import tv.own.owntv.mobile.ui.screens.live.ChannelGrouping

/**
 * The guide Sports reads, made to say what the Guide page says. Core reads every feed at once, so an American
 * feed's "ESPN" put its programme on the Brazilian ESPN. Two rules settle it:
 *
 * - where feeds overlap on one guide id, the one higher in EPG sources wins, as on the Guide page;
 * - where copies of one channel read different guide ids, all follow the local one ([LocalGuide]).
 */
class LocalWatchData(
    private val base: WatchData,
    private val epgDao: EpgDao,
    private val epgSources: EpgSourceStore,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
) : WatchData by base {

    /** The guide id each channel follows, by its [ChannelGrouping] key; asked again when anything changes. */
    private val followed = ConcurrentHashMap<String, String>()
    @Volatile private var followedAt = ""

    override suspend fun fingerprint(): String = base.fingerprint() + "|" + epgSources.getAll().map { it.id }.hashCode()

    override suspend fun programmes(from: Long, to: Long, minStop: Long): List<EpgProgrammeLite> = withContext(Dispatchers.IO) {
        val rows = base.programmes(from, to, minStop)
        if (rows.isEmpty() || epgSources.getAll().size + sourceDao.allSourceIds().size < 2) return@withContext rows
        val priority = epgSources.priority()
        val kept = HashSet<Long>()
        // A few channels at a time: a large guide's day never sits in memory whole.
        rows.map { it.epgChannelId }.distinct().chunked(CHANNELS_AT_ONCE).forEach { keys ->
            epgDao.programmeSummariesForChannels(keys, from, to).groupBy { it.epgChannelId }.values
                .forEach { listed -> priority.resolve(listed).mapTo(kept) { it.id } }
        }
        rows.filter { it.id in kept }
    }

    override suspend fun channelsForGuideKeys(epgKeys: Set<String>): Map<String, List<ChannelEntity>> {
        val found = base.channelsForGuideKeys(epgKeys)
        if (found.isEmpty()) return found
        val print = fingerprint()
        if (print != followedAt) { followed.clear(); followedAt = print }
        val profile = activeProfileSources(settings, sourceDao).first().profileId
        val cust = customize.observe(profile, MediaType.LIVE).first()
        return found.mapValues { (key, channels) ->
            channels.filter { ch ->
                val name = ChannelGrouping.keyOf(ch.matchName) ?: return@filter true
                val guide = followed[name] ?: localGuide(ch, name, cust, key).also { followed[name] = it }
                guide == key
            }
        }.filterValues { it.isNotEmpty() }
    }

    private suspend fun localGuide(channel: ChannelEntity, name: String, cust: SectionCustomizations, own: String): String {
        val words = ProviderTags.parse(channel.matchName).name.split(NOT_WORD).filter { it.isNotEmpty() && ChannelGrouping.keyOf(it) != null }
        val copies = if (words.isEmpty()) emptyList() else base.channelsNamingAll(words).filter { ChannelGrouping.keyOf(it.matchName) == name }
        val ids = copies.mapNotNull { guideIdOf(it, cust) }
        if (ids.distinct().size < 2) return ids.firstOrNull() ?: own
        val filled = withContext(Dispatchers.IO) { epgDao.epgIdsWithProgrammes(ids.distinct()) }.toSet()
        return LocalGuide.choose(ids.filter { it in filled }) ?: own
    }

    /** The user's own match first, then the playlist's id, as everywhere. */
    private fun guideIdOf(channel: ChannelEntity, cust: SectionCustomizations): String? =
        (cust.epgMatchResolver.epgIdFor(channel) ?: channel.epgChannelId)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }

    private companion object {
        const val CHANNELS_AT_ONCE = 200
        val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    }
}

/** Which of a channel's guide ids is the one shown here. */
internal object LocalGuide {

    /**
     * [ids], one per copy of the channel in playlist order: a Brazilian id first, one that names another
     * country last, then the id most copies read, then the first.
     */
    fun choose(ids: List<String>): String? =
        ids.distinct().minWithOrNull(compareBy({ rank(it) }, { id -> -ids.count { it == id } }, { ids.indexOf(it) }))

    private fun rank(id: String): Int = when {
        BRAZIL.containsMatchIn(id) -> 0
        ABROAD.containsMatchIn(id) -> 2
        else -> 1
    }

    private val BRAZIL = Regex("""\.br\b|[\s(\[_-]br[)\]]?$|brasil|brazil""")

    /** "espn.us", "espn.us2", "espn.us_locals1", "espn (us)". */
    private val ABROAD = Regex("""\.(?:us|uk|ca|au|nz|mx|ar|cl|co|pe|uy|pt|es|fr|it|de|nl|tr|in|za)(?:\d|_\w+)?$|[\s(\[](?:us|usa|uk|latam)[)\]]?$""")
}
