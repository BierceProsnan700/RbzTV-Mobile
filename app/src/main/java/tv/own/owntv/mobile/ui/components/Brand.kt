package tv.own.owntv.mobile.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.brand.AppIcon
import tv.own.owntv.core.brand.AppIconSwitcher
import tv.own.owntv.mobile.R

/**
 * The icon colour the launcher shows right now. The in-app logo follows it, not the saved choice, so
 * logo and home-screen icon change together after the restart.
 */
@Composable
fun rememberAppliedIcon(): AppIcon {
    val context = LocalContext.current
    return remember(context) { AppIconSwitcher.applied(context) }
}

/** The icon's own drawing, for the header, the wizard and About. */
@Composable
fun BrandMark(icon: AppIcon, size: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(if (size <= 32.dp) icon.markSmall else icon.mark), contentDescription = null, modifier = modifier.size(size))
}

/** RbzTV's names for its icons; core's enum keeps the slots, its drawings and names are replaced. */
val AppIcon.nameRes: Int
    get() = when (this) {
        AppIcon.EGGSHELL -> R.string.rbz_icon_blue
        AppIcon.COBALT -> R.string.rbz_icon_night
        AppIcon.PIXEL -> R.string.rbz_icon_duo
        AppIcon.PETROL -> R.string.rbz_icon_white
        AppIcon.BOARD -> R.string.rbz_icon_black
        AppIcon.OLIVE_CREAM -> R.string.rbz_icon_silver
        AppIcon.TOMATO -> R.string.rbz_icon_red
        AppIcon.SUNFLOWER -> R.string.rbz_icon_amber
        AppIcon.OLIVE -> R.string.rbz_icon_violet
    }

/** The wordmark: the app's name, "Rbz" in the text colour and "TV" in the accent, sized to fit [width]. */
@Composable
fun Wordmark(width: Dp, modifier: Modifier = Modifier) {
    val name = stringResource(R.string.app_name)
    val palette = tv.own.owntv.mobile.ui.stage.LocalStagePalette.current
    val accent = tv.own.owntv.mobile.ui.stage.stageAccent.accent
    Text(
        text = buildAnnotatedString {
            append(name.dropLast(2))
            withStyle(SpanStyle(color = accent)) { append(name.takeLast(2)) }
        },
        style = tv.own.owntv.mobile.ui.stage.stageText(width.value * 0.22f, 800),
        color = palette.text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.widthIn(max = width),
    )
}
