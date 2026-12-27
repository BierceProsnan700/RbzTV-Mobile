package tv.own.owntv.mobile.ui.screens.home

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.picks.HomePicks
import tv.own.owntv.mobile.picks.PickRow
import tv.own.owntv.mobile.picks.PickedTitle
import tv.own.owntv.mobile.ui.components.titlePoster
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StagePoster
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageText

class OscarsViewModel(private val picks: HomePicks) : ViewModel() {
    private val _films = MutableStateFlow<List<PickedTitle>?>(null)

    /** Every nominated film the playlists have, the latest ceremony first; null until read. */
    val films: StateFlow<List<PickedTitle>?> = _films

    /** Asked on every visit: a film hidden or a folder locked meanwhile is no longer listed. */
    fun load() {
        viewModelScope.launch { _films.value = picks.titles(PickRow.OSCARS) }
    }
}

/** Every film nominated for an Oscar that the playlists have, three to a row under the year of its ceremony. */
@Composable
fun OscarsScreen(onOpenMovie: (Long) -> Unit, modifier: Modifier = Modifier, vm: OscarsViewModel = koinViewModel()) {
    val films by vm.films.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.load() }
    val palette = LocalStagePalette.current
    val shown = films
    if (shown.isNullOrEmpty()) {
        Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            if (shown == null) CircularProgressIndicator(color = stageAccent.accent)
            else Text(stringResource(R.string.rbz_oscars_none), style = stageText(13.5f, 500), color = palette.muted)
        }
        return
    }
    val ceremonies = remember(shown) { shown.groupBy { it.oscar?.ceremony }.values.toList() }
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 24.dp)) {
        ceremonies.forEach { nominated ->
            val oscar = nominated.first().oscar ?: return@forEach
            item(key = "ceremony" + oscar.ceremony) {
                Text(
                    stringResource(R.string.rbz_oscars_of, formatYear(oscar.held)),
                    style = stageText(17f, 800), color = palette.text,
                    modifier = Modifier.padding(top = 8.dp, bottom = 10.dp),
                )
            }
            items(nominated.chunked(COLUMNS), key = { row -> row.first().itemId }) { row ->
                Row(Modifier.padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { film ->
                        val won = film.oscar?.won == true
                        StagePoster(
                            imageUrl = titlePoster(MediaType.MOVIE, film.name, film.year, film.posterUrl),
                            fallbackUrl = film.posterUrl,
                            title = film.name,
                            rating = film.rating?.takeIf { it > 0 }?.let { formatRating(it) },
                            badge = stringResource(oscarBadge(won)),
                            badgeGold = won,
                            onClick = { onOpenMovie(film.itemId) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@StringRes
internal fun oscarBadge(won: Boolean): Int = if (won) R.string.rbz_oscar_winner else R.string.rbz_oscar_nominee

private const val COLUMNS = 3
