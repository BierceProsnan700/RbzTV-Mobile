package tv.own.owntv.mobile.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.mobile.titles.MovieGenres
import tv.own.owntv.mobile.titles.SeriesGenres

/**
 * The poster of a film or a show: TMDB's when the title is known for certain, so that all look alike and a wrong one of
 * the playlist is put right, else the playlist's [own]. Read from what the phone already has, without a request.
 */
@Composable
fun titlePoster(type: MediaType, name: String, year: Int?, own: String?): String? {
    val titles = if (type == MediaType.MOVIE) koinInject<MovieGenres>() else koinInject<SeriesGenres>()
    val index by titles.current().collectAsStateWithLifecycle()
    return remember(index, name, year, own) {
        index?.let { it.posterOf(it.idOf(name, year, own)) }?.let { MetadataImages.poster(it, size = SIZE) } ?: own
    }
}

/** 342 wide: sharp at three posters a row, at a third of the bytes of the next size. */
private const val SIZE = "w342"
