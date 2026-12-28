package tv.own.owntv.mobile.ui.screens.sports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.SheetScroll
import tv.own.owntv.mobile.ui.stage.StageButton
import tv.own.owntv.mobile.ui.stage.StageButtonStyle
import tv.own.owntv.mobile.ui.stage.StageGroupLabel
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.StageTool
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * What the Sports page shows: the followed sports (a tap ticks or unticks all of its leagues) and every
 * followed league, with how many matches it has on the shown day ([counts]; null where no day is shown).
 * Nothing changes on the page until the button.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HubFilterSheet(
    filter: ChipFilter,
    counts: Map<String, Int>?,
    onChoose: (Set<HubChip>, Set<String>) -> Unit,
    onChooseSports: () -> Unit,
    onDismiss: () -> Unit,
) {
    val followed = filter.followed
    val all = remember(followed) { followed.mapTo(HashSet()) { it.key } }
    var chosen by remember { mutableStateOf<Set<String>>(filter.chosenLeagues.mapTo(HashSet()) { it.key }) }
    val sports = remember(followed) { followed.map { it.sport }.distinct() }
    MobileBottomSheet(onDismissRequest = onDismiss) {
        StageSheetHeader(stringResource(R.string.rbz_filter_title))
        SheetScroll {
            if (sports.size > 1) {
                StageGroupLabel(stringResource(R.string.sports_title))
                FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    sports.forEach { s ->
                        val keys = followed.filter { it.sport == s }.mapTo(HashSet()) { it.key }
                        val on = keys.any { it in chosen }
                        StageTool(onClick = { chosen = if (on) chosen - keys else chosen + keys }, label = "${sportEmoji(s)} ${sportLabel(s)}", on = on)
                    }
                }
            }
            StageGroupLabel(stringResource(R.string.sports_followed_leagues))
            val every = chosen.size == all.size
            StageMenuItem(
                stringResource(if (every) R.string.rbz_untick_all else R.string.rbz_tick_all),
                onClick = { chosen = if (every) emptySet() else all }, icon = if (every) MobileIcons.Close else MobileIcons.Check,
            )
            followed.forEach { l ->
                val n = counts?.let { it[l.key] ?: 0 }
                StageMenuItem(
                    leagueLabel(l), onClick = { chosen = if (l.key in chosen) chosen - l.key else chosen + l.key },
                    leading = { Text(sportEmoji(l.sport), style = stageText(16f, 500), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    value = n?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.sports_hub_matches, it, it) },
                    checked = l.key in chosen,
                )
            }
            StageMenuItem(stringResource(R.string.rbz_follow_more_leagues), onClick = { onDismiss(); onChooseSports() }, icon = MobileIcons.Add)
        }
        val shown = counts?.filterKeys { it in chosen }?.values?.sum()
        StageButton(
            onClick = {
                val (chips, leagues) = LeagueChoice.toChips(followed, chosen, filter.myTeams)
                onChoose(chips, leagues)
                onDismiss()
            },
            text = if (shown != null && shown > 0 && !filter.myTeams) pluralStringResource(R.plurals.rbz_show_matches, shown, shown) else stringResource(R.string.rbz_apply),
            style = StageButtonStyle.PRIMARY, enabled = chosen.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
        )
    }
}
