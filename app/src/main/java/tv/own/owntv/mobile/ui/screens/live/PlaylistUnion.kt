package tv.own.owntv.mobile.ui.screens.live

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

/** The playlist whose categories lead Live TV, kept on this phone; the first one added until another is chosen. */
object MainPlaylist {
    private const val PREFS = "rbztv"
    private const val KEY = "main_playlist"
    private val state = MutableStateFlow(-1L)
    val chosen: StateFlow<Long> = state

    fun start(context: Context) {
        state.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(KEY, -1L)
    }

    fun choose(context: Context, sourceId: Long) {
        state.value = sourceId
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY, sourceId).apply()
    }

    /** [sourceIds], in the order they were added, with the main one first. */
    fun lead(sourceIds: List<Long>, chosen: Long): List<Long> =
        if (chosen in sourceIds) listOf(chosen) + (sourceIds - chosen) else sourceIds
}

/**
 * What the other playlists add to the main one. A channel an earlier playlist has is not listed again under
 * another category: it stays a source of that channel. A category left with nothing new is not shown.
 */
internal class Union(
    /** Channels already listed elsewhere, by id. */
    val leftOut: Set<Long> = emptySet(),
    /** Categories with nothing but those. */
    val emptied: Set<Long> = emptySet(),
    /** The category each channel is listed in, by its [ChannelGrouping] key. */
    private val homes: Map<String, Long> = emptyMap(),
    /** Rows by category, for playlists too large to be read again for a number; null with one playlist. */
    val counts: ChannelCounts? = null,
    /** While the playlists are still being read: the main one, whose categories are the only ones sure to stay. */
    val onlySource: Long? = null,
) {
    /** The category to look for [channel] in: its own, or the one that lists its copy. */
    fun folderOf(channel: ChannelEntity): Long? =
        if (channel.id in leftOut) ChannelGrouping.keyOf(channel.matchName)?.let(homes::get) ?: channel.categoryId else channel.categoryId

    fun shows(category: LiveCategory): Boolean {
        val id = (category.key as? tv.own.owntv.core.live.LiveKey.Folder)?.id ?: return true
        return id !in emptied && (onlySource == null || category.sourceId == null || category.sourceId == onlySource)
    }

    /** One playlist's channels, as far as telling them apart goes. */
    class Rows(val ids: LongArray, val categories: LongArray, val keys: Array<String?>)

    companion object {
        /** A channel with no category. */
        const val NONE = -1L

        /** [playlists] with the main one first, each in its own order. The main one is left as it is. */
        fun of(playlists: List<Rows>): Union {
            if (playlists.size < 2) return Union()
            val homes = HashMap<String, Long>()
            val leftOut = HashSet<Long>()
            val listed = HashSet<Long>()
            val all = HashSet<Long>()
            val counts = ChannelCounts()
            playlists.forEachIndexed { p, rows ->
                for (i in rows.ids.indices) {
                    val category = rows.categories[i]
                    val key = rows.keys[i]
                    if (category != NONE) all += category
                    // Beside its copy in the same category it is that category's one row already.
                    val home = key?.let { homes.getOrPut(it) { category } } ?: category
                    if (p > 0 && home != category) {
                        leftOut += rows.ids[i]
                    } else {
                        if (category != NONE) listed += category
                        counts.add(category.takeIf { it != NONE }, key)
                    }
                }
            }
            return Union(leftOut, all - listed, homes.filterValues { it != NONE }, counts)
        }
    }
}

/** The [Union] of the playlists in use, read again when one is updated or another leads. */
class PlaylistUnion(
    private val channelDao: ChannelDao,
    sourceDao: SourceDao,
    settings: SettingsRepository,
) {
    private class Kept(val syncedAt: Long?, val rows: Union.Rows)

    private val kept = HashMap<Long, Kept>()

    @OptIn(ExperimentalCoroutinesApi::class)
    internal val view: StateFlow<Union> = combine(
        activeProfileSources(settings, sourceDao).map { c -> c.sources.filter { it.syncLive } }.distinctUntilChanged(),
        MainPlaylist.chosen,
    ) { sources, chosen ->
        val byId = sources.associateBy { it.id }
        MainPlaylist.lead(sources.map { it.id }, chosen).map(byId::getValue)
    }.flatMapLatest { sources ->
        flow {
            if (sources.size < 2) return@flow emit(Union())
            if (sources.any { kept[it.id] == null }) emit(Union(onlySource = sources.first().id))
            emit(Union.of(sources.map { rowsOf(it) }))
        }
    }.stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Lazily, Union())

    private suspend fun rowsOf(source: SourceEntity): Union.Rows {
        kept[source.id]?.takeIf { it.syncedAt == source.lastSyncAt }?.let { return it.rows }
        val channels = channelDao.snapshotAll(listOf(source.id), Int.MAX_VALUE)
        val rows = Union.Rows(
            ids = LongArray(channels.size) { channels[it].id },
            categories = LongArray(channels.size) { channels[it].categoryId ?: Union.NONE },
            keys = Array(channels.size) { ChannelGrouping.keyOf(channels[it].matchName) },
        )
        kept[source.id] = Kept(source.lastSyncAt, rows)
        return rows
    }
}
