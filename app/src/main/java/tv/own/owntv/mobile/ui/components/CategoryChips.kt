package tv.own.owntv.mobile.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageIcon
import tv.own.owntv.mobile.ui.stage.stageAccent
import tv.own.owntv.mobile.ui.stage.stageClickable
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * A place's categories as one scrolling line of chips, for Live TV, Movies and Series: the quick way between
 * a few of them. Holding a chip opens that category's menu. With [onAll], the line starts with a button that
 * opens the whole list. The [selected] index is brought into view.
 */
@Composable
fun <T> CategoryChips(
    items: List<T>,
    selected: Int,
    keyOf: (T) -> String,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onHold: (T) -> Unit,
    modifier: Modifier = Modifier,
    allLabel: String? = null,
    onAll: (() -> Unit)? = null,
) {
    val palette = LocalStagePalette.current
    val accent = stageAccent
    val row = rememberLazyListState()
    val lead = if (onAll != null) 1 else 0
    LaunchedEffect(items, selected) {
        val at = selected + lead
        if (selected >= 0 && row.layoutInfo.visibleItemsInfo.none { it.index == at }) row.scrollToItem(at)
    }
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        state = row,
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (onAll != null) item(key = "all-categories") {
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.cardSolid)
                    .stageClickable(interaction, onAll, null, Role.Button)
                    .semantics { allLabel?.let { contentDescription = it } }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center,
            ) { StageIcon(MobileIcons.GridView, 18.dp, accent.accent) }
        }
        items(count = items.size, key = { keyOf(items[it]) }) { index ->
            val item = items[index]
            val on = index == selected
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(if (on) accent.accent else palette.cardSolid)
                    .stageClickable(interaction, { onSelect(item) }, { onHold(item) }, Role.Tab)
                    .semantics { this.selected = on }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label(item), style = stageText(14f, 700),
                    color = if (on) accent.onAccent else palette.item, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
