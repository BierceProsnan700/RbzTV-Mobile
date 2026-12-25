package tv.own.owntv.mobile.ui.screens.live

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.ui.components.MobileBottomSheet
import tv.own.owntv.mobile.ui.components.MobileIcons
import tv.own.owntv.mobile.ui.components.sheetListHeight
import tv.own.owntv.mobile.ui.screens.home.formatCount
import tv.own.owntv.mobile.ui.stage.LocalStagePalette
import tv.own.owntv.mobile.ui.stage.StageMenuItem
import tv.own.owntv.mobile.ui.stage.StageSearchField
import tv.own.owntv.mobile.ui.stage.StageSettingRow
import tv.own.owntv.mobile.ui.stage.StageSheetHeader
import tv.own.owntv.mobile.ui.stage.stageText

/**
 * "Organize new categories": what each playlist added to the main one (how many of its channels became
 * sources, how many are new), then every new category with where it goes. A tap picks another place;
 * "Accept suggestions" takes all the suggested ones at once. Nothing moves until the user says so.
 */
@Composable
internal fun OrganizeCategoriesSheet(plan: CategoryPlan, playlists: Map<Long, String>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val palette = LocalStagePalette.current
    var placing by remember { mutableStateOf<FreshCategory?>(null) }
    placing?.let { category ->
        CategoryHomeSheet(category, plan.homes, onPick = { home -> CategoryMerges.put(context, mapOf(category.key to home)) }, onDismiss = { placing = null })
        return
    }
    val title = stringResource(R.string.rbz_organize)
    val suggested = plan.categories.filter { it.home == null && it.suggestion != null }
    MobileBottomSheet(onDismissRequest = onDismiss, title = title) {
        StageSheetHeader(title = title)
        LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
            items(plan.playlists, key = { "p${it.sourceId}" }) { p ->
                StageSettingRow(
                    title = playlists[p.sourceId].orEmpty(),
                    subtitle = stringResource(R.string.rbz_added_line, formatCount(p.total), formatCount(p.joined), formatCount(p.fresh)),
                    icon = MobileIcons.LiveTv,
                    role = null,
                )
            }
            if (suggested.isNotEmpty()) item(key = "accept") {
                StageMenuItem(
                    stringResource(R.string.rbz_accept_suggestions),
                    onClick = { CategoryMerges.put(context, suggested.associate { it.key to it.suggestion }) },
                    icon = MobileIcons.Check,
                    count = formatCount(suggested.size),
                    filled = true,
                )
            }
            items(plan.categories, key = { it.key }) { c ->
                StageSettingRow(
                    title = c.title,
                    subtitle = when {
                        c.home != null -> stringResource(R.string.rbz_home_in, c.home)
                        c.suggestion != null -> stringResource(R.string.rbz_home_suggested, c.suggestion)
                        else -> stringResource(R.string.rbz_home_own)
                    },
                    subtitleColor = if (c.home != null) palette.item else null,
                    onClick = { placing = c },
                ) { Text(formatCount(c.channels), style = stageText(12f, 600), color = palette.dim) }
            }
            if (plan.categories.isEmpty()) item(key = "none") {
                Text(
                    stringResource(R.string.rbz_organize_done),
                    style = stageText(13f, 600),
                    color = palette.body,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 18.dp),
                )
            }
        }
    }
}

/** Where one category goes: by itself, the suggested place, any other category, or a new name typed in the field. */
@Composable
internal fun CategoryHomeSheet(category: FreshCategory, homes: List<String>, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val shown = remember(homes, q) { homes.filter { it != category.title && it.contains(q, ignoreCase = true) } }
    fun pick(home: String?) {
        onPick(home)
        onDismiss()
    }
    MobileBottomSheet(onDismissRequest = onDismiss, title = category.title) {
        StageSheetHeader(title = category.title, subtitle = stringResource(R.string.rbz_join_category))
        StageSearchField(
            value = query,
            onValueChange = { query = it },
            placeholder = stringResource(R.string.rbz_home_search),
            imeAction = ImeAction.Done,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 8.dp),
        )
        LazyColumn(Modifier.heightIn(max = sheetListHeight())) {
            if (q.isEmpty()) {
                item(key = "own") {
                    StageMenuItem(stringResource(R.string.rbz_home_own), onClick = { pick(null) }, icon = MobileIcons.LiveTv, checked = category.home == null)
                }
                category.suggestion?.let { s ->
                    item(key = "suggested") { StageMenuItem(s, onClick = { pick(s) }, icon = MobileIcons.Star, count = stringResource(R.string.rbz_suggestion)) }
                }
            } else if (CategoryJoin.keyOf(q) != null && homes.none { CategoryJoin.keyOf(it) == CategoryJoin.keyOf(q) }) {
                item(key = "create") { StageMenuItem(stringResource(R.string.rbz_home_create, q), onClick = { pick(q) }, icon = MobileIcons.Add) }
            }
            items(shown, key = { "h$it" }) { home ->
                StageMenuItem(home, onClick = { pick(home) }, checked = home == category.home)
            }
        }
    }
}
