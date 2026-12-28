package tv.own.owntv.mobile.ui.screens.live

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveKey

class ChannelPlacerTest {
    private val folders = LinkedHashMap<Long, LiveCategory>()
    private var next = 0L

    private fun playlist(source: Long, vararg categories: Pair<String, List<String>>): Union.Rows {
        val rows = categories.flatMap { (title, names) ->
            val id = 100 * source + folders.size
            folders[id] = LiveCategory(LiveKey.Folder(id), title = title, sourceId = source)
            names.map { Triple(++next, id, it) }
        }
        return Union.Rows(
            LongArray(rows.size) { rows[it].first }, LongArray(rows.size) { rows[it].second },
            Array(rows.size) { ChannelGrouping.nameKeyOf(rows[it].third) }, source, Array(rows.size) { rows[it].third },
        )
    }

    private val main = playlist(
        1,
        "TV ABERTA | SBT" to listOf("SBT SP", "SBT RIO", "SBT JANGADEIRO"),
        "TV ABERTA | OUTROS" to listOf("TV GAZETA", "TV BRASIL", "REDE UM", "REDE DOIS"),
        "FILMES E SÉRIES" to listOf("CANAL BRASIL", "WARNER", "AXN"),
        "ESPORTES | PRIME VIDEO" to listOf("PRIME VIDEO 1", "PRIME VIDEO 2", "PRIME VIDEO 3"),
        "RÁDIOS FM" to listOf("GOSPEL"),
        "ADULTOS" to listOf("Sexy Um"),
    )

    private class World(val union: Union, val strip: List<LiveCategory>, val placement: Placement, val shown: List<LiveCategory>)

    private fun world(vararg others: Union.Rows, rules: Map<String, String> = emptyMap(), places: Map<String, String> = emptyMap()): World {
        val rows = listOf(main) + others
        val titles = folders.mapValues { it.value.title.orEmpty() }
        val found = ChannelAliases.find(rows, { CategoryKind.of(titles[it]) }, places.keys)
        ChannelAliases.use(found)
        val union = Union.of(rows.map { it.under(found.same) }, found.channels, titles)
        val strip = folders.values.filter(union::shows)
        val placement = ChannelPlacer.place(strip, 1, union, rules, places)
        return World(union, strip, placement, ChannelPlacer.arrange(strip, 1, placement, rules))
    }

    private fun World.told(name: String) = placement.channels.values.flatten().first { it.name == name }

    @After
    fun forget() = ChannelAliases.use(ChannelAliases.Found())

    @Test
    fun `a channel written another way is a source of the one there`() {
        val w = world(playlist(2, "ABERTOS" to listOf("GAZETA FHD", "SBT TV JANGADEIRO FHD", "SBT SÃO PAULO HD"), "FILMES" to listOf("WARNER CHANNEL")))
        assertEquals(4, w.union.aliased.size)
        assertTrue(w.union.fresh.isEmpty())
        assertEquals(ChannelGrouping.keyOf("TV GAZETA"), ChannelGrouping.keyOf("GAZETA FHD"))
        assertEquals(setOf("TV GAZETA", "GAZETA FHD"), ChannelAliases.spellings(ChannelGrouping.keyOf("TV GAZETA")!!))
        assertTrue(w.shown.none { it.tucked })
    }

    @Test
    fun `another word, number, country or kind is another channel`() {
        val w = world(playlist(2, "X" to listOf("REDE BRASIL", "PRIME VIDEO 4", "US| WARNER CHANNEL", "REDE GOSPEL")))
        assertTrue(w.union.aliased.isEmpty())
        // Only one of the two there, and still not the same.
        assertFalse(NameParts.of("TV BRASIL").agrees(NameParts.of("CANAL BRASIL")))
    }

    @Test
    fun `a network goes to its category, whatever group it came in`() {
        val w = world(playlist(2, "CANAIS H265" to listOf("SBT BRASILIA", "PRIME VIDEO 6", "PRIME BOX BRAZIL")))
        assertEquals("TV ABERTA | SBT", w.told("SBT BRASILIA").home)
        assertEquals("ESPORTES | PRIME VIDEO", w.told("PRIME VIDEO 6").home)
        assertNull(w.told("PRIME BOX BRAZIL").home)
        assertEquals(listOf("CANAIS H265"), w.shown.filter { it.tucked }.map { it.title })
    }

    @Test
    fun `the rest follows the known channels of its group, but not those of a network`() {
        val w = world(
            playlist(2, "ABERTOS" to listOf("REDE UM", "REDE DOIS", "CANAL NOVO"), "A FAZENDA" to listOf("SBT SP", "SBT RIO", "CAM 01")),
        )
        assertEquals("TV ABERTA | OUTROS", w.told("CANAL NOVO").home)
        assertNull(w.told("CAM 01").home)
        assertEquals(listOf("A FAZENDA"), w.shown.filter { it.tucked }.map { it.title })
        assertEquals(1, w.placement.vacated.size)
    }

    @Test
    fun `lists and counts have each moved channel once, in its new place`() {
        val w = world(playlist(2, "SORTIDOS" to listOf("SBT BRASILIA", "SBT BRASILIA HD", "OUTRO")), playlist(3, "MAIS" to listOf("SBT BRASILIA FHD")))
        val sbt = folders.values.first { it.title == "TV ABERTA | SBT" }.key as LiveKey.Folder
        val from = folders.values.first { it.title == "SORTIDOS" }.key as LiveKey.Folder
        assertEquals(listOf(sbt.id, from.id), w.placement.toRead(listOf(sbt.id)))
        assertEquals(4, w.placement.counts!!.of(sbt.id))
        assertEquals(1, w.placement.counts!!.of(from.id))
        assertEquals(3, w.union.counts!!.of(sbt.id))
        val copy = ChannelEntity(id = 999, sourceId = 3, categoryId = 7, name = "SBT BRASILIA FHD", streamUrl = "http://x", remoteId = "z")
        assertEquals(sbt.id, w.placement.homeOf(copy))
    }

    @Test
    fun `what the user chose wins, for a channel and for a category`() {
        val other = playlist(2, "SORTIDOS" to listOf("SBT BRASILIA", "OUTRO", "GAZETA"))
        val key = { name: String -> ChannelGrouping.nameKeyOf(name)!! }
        val w = world(other, places = mapOf(key("SBT BRASILIA") to ChannelPlaces.OWN, key("OUTRO") to "FILMES E SÉRIES", key("GAZETA") to ChannelPlaces.OWN))
        assertNull(w.told("SBT BRASILIA").home)
        assertEquals("FILMES E SÉRIES", w.told("OUTRO").home)
        assertTrue(w.union.aliased.isEmpty())

        val alone = world(other, rules = mapOf(CategoryJoin.keyOf("SORTIDOS")!! to "SORTIDOS"))
        assertTrue(alone.placement.moved.isEmpty())
        assertFalse(alone.shown.first { it.title == "SORTIDOS" }.tucked)
        val plan = CategoryOrganizer.plan(alone.strip, 1, mapOf(CategoryJoin.keyOf("SORTIDOS")!! to "SORTIDOS"), alone.union, alone.placement)
        assertTrue(plan.categories.single().alone)
        assertEquals(0, plan.undecided)
    }

    @Test
    fun `adult and locked categories neither give nor receive`() {
        val rows = playlist(2, "XXX ADULTOS" to listOf("SBT PRIVE", "Sexy Dois"))
        assertTrue(world(rows).placement.moved.isEmpty())
        val sbt = folders.values.first { it.title == "TV ABERTA | SBT" }
        folders[(sbt.key as LiveKey.Folder).id] = sbt.copy(locked = true)
        assertTrue(world(playlist(3, "NOVA" to listOf("SBT BRASILIA"))).placement.moved.isEmpty())
    }

    @Test
    fun `folders named after a quality are not one`() {
        assertEquals(3, listOf("CANAIS 4K", "CANAIS H265", "4K").map(CategoryJoin::keyOf).toSet().size)
        assertTrue(CategoryOrganizer.wordsOf("CANAIS 4K").isEmpty())
    }

    @Test
    fun `one playlist is left as it is`() {
        val w = world()
        assertTrue(w.shown.none { it.tucked })
        assertEquals(6, w.shown.size)
    }
}
