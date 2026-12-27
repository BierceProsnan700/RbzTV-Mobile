package tv.own.owntv.mobile.ui.shell

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import tv.own.owntv.mobile.R
import tv.own.owntv.mobile.playlist.SyncKeeper
import tv.own.owntv.mobile.ui.screens.settings.StageConfirmSheet

/**
 * Asks before Back leaves the app: a swipe from the edge meant for a list used to close it without a word.
 *
 * Placed before the shell, so every screen, sheet and page with a Back of its own is asked first and this one
 * only hears the Back nobody else wants. Leaving puts the app behind the others, as Android itself does.
 */
@Composable
fun ExitGuard() {
    val activity = LocalActivity.current
    var asking by remember { mutableStateOf(false) }
    BackHandler(enabled = !asking) { asking = true }
    if (!asking) return
    val context = LocalContext.current
    val syncing by remember(context) { SyncKeeper.running(context) }.collectAsState(false)
    StageConfirmSheet(
        title = stringResource(R.string.rbz_exit_title),
        text = if (syncing) stringResource(R.string.rbz_exit_syncing) else null,
        confirm = stringResource(R.string.common_exit),
        onConfirm = { activity?.moveTaskToBack(true) },
        onDismiss = { asking = false },
    )
}
