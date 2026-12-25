package tv.own.owntv.mobile.sports

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import org.koin.core.context.GlobalContext
import tv.own.owntv.core.brand.AppIconSwitcher
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.sports.MatchNotifications
import tv.own.owntv.core.sports.model.Match
import tv.own.owntv.core.sports.model.MatchState
import tv.own.owntv.mobile.R

/**
 * "Watch" on a match's alerts and reminders, straight to its channel. Core builds those notifications and
 * arrives compiled, so the build calls these from `MatchNotifications` (see `AlertWatchTransform` in
 * app/build.gradle.kts).
 */
object AlertWatch {

    /** The extra that asks the match's page to open its channel at once. */
    const val EXTRA_WATCH = "br.com.rbztv.extra.WATCH_MATCH"

    /** The match of the notification being built on this thread. */
    private val subject = ThreadLocal<Match>()

    @JvmStatic
    fun about(match: Match) = subject.set(match)

    /** The notification, with Watch while there is something to watch. */
    @JvmStatic
    fun build(builder: NotificationCompat.Builder): Notification {
        val match = subject.get()
        subject.remove()
        if (match != null && (match.state == MatchState.IN || match.state == MatchState.PRE)) runCatching {
            val koin = GlobalContext.get()
            val words = AppLocale.wrap(koin.get<Context>(), koin.get<LocaleStore>().currentTag.value)
            builder.addAction(0, words.getString(R.string.content_key_watch), intentFor(match))
        }
        return builder.build()
    }

    /** The live score card's own Watch: core's opens only the match page. */
    @JvmStatic
    @Suppress("UNUSED_PARAMETER")
    fun watch(from: MatchNotifications, match: Match): PendingIntent = intentFor(match)

    private fun intentFor(match: Match): PendingIntent {
        val context = GlobalContext.get().get<Context>()
        val intent = Intent(Intent.ACTION_MAIN)
            .setComponent(AppIconSwitcher.launchComponent(context))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MatchNotifications.EXTRA_MATCH_KEY, match.key)
            .putExtra(EXTRA_WATCH, true)
        // Extras do not tell two pending intents apart: the page's own must stay as it is.
        val code = match.key.hashCode() xor WATCH_CODE
        return PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private const val WATCH_CODE = 0x5742
}
