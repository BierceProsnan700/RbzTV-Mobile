package tv.own.owntv.mobile.ui.stage

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * TMDB title art (a film's or show's logo), the TV's `StageTitleArt`. Each logo is looked at once when it
 * loads, and what would vanish into the page is redrawn: white lettering on the light page, dark lettering on
 * the dark one ([LogoInk]). Art with its own solid background is left as it is. [onFailed] lets the caller fall
 * back to the text title. [onVideo]: over the picture, which counts as a dark page in both themes.
 */
@Composable
fun StageTitleArt(
    url: String,
    contentDescription: String?,
    onFailed: () -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.CenterStart,
    onVideo: Boolean = false,
) {
    val palette = LocalStagePalette.current
    val light = palette.isLight && !onVideo
    val ink = if (onVideo) Color.White.toArgb() else palette.text.toArgb()
    var inked by remember(url, ink) { mutableStateOf(InkedArt.cache[url to ink]) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Pixels can only be read from a software bitmap.
    val model = remember(url) { ImageRequest.Builder(context).data(url).allowHardware(false).build() }
    // Not shown as it came while it is looked at: dark lettering would flash into light.
    var looked by remember(url, ink) { mutableStateOf(false) }
    val shown = inked
    if (shown != null) {
        Image(shown, contentDescription, modifier, alignment = alignment, contentScale = ContentScale.Fit)
        return
    }
    AsyncImage(
        model = model,
        contentDescription = contentDescription,
        contentScale = ContentScale.Fit,
        alignment = alignment,
        alpha = if (looked) 1f else 0f,
        onState = { state ->
            when (state) {
                is AsyncImagePainter.State.Error -> onFailed()
                is AsyncImagePainter.State.Success -> if (!looked) {
                    val source = state.result.image.toBitmap()
                    scope.launch {
                        val result = withContext(Dispatchers.Default) { runCatching { InkedArt.of(source, ink, light) }.getOrNull() }
                        if (result != null) {
                            InkedArt.cache[url to ink] = result
                            inked = result
                        }
                        looked = true
                    }
                }
                else -> Unit
            }
        },
        modifier = modifier,
    )
}

private object InkedArt {
    /** Per logo URL and ink, so a logo is only redrawn once per run. */
    val cache = java.util.concurrent.ConcurrentHashMap<Pair<String, Int>, ImageBitmap>()

    /** Null when the art is better left as it is. */
    fun of(source: Bitmap, ink: Int, lightPage: Boolean): ImageBitmap? {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return null
        val px = IntArray(w * h)
        source.getPixels(px, 0, w, 0, 0, w, h)
        if (!LogoInk.redraw(px, w, ink, lightPage)) return null
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}
