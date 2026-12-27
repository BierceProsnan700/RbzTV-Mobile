package tv.own.owntv.mobile.playback

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import tv.own.owntv.player.LiveDiagnosticsLog

/**
 * Notes why Android ended the app the last times, for the file More › Error log › Export writes. Core's own
 * record holds only Kotlin errors: a crash in native code, a lack of memory or a frozen screen left nothing.
 */
object PastExits {
    private const val KEPT = 8

    fun note(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(null, 0, KEPT).asReversed().forEach { exit ->
                    LiveDiagnosticsLog.event(
                        "past exit ${java.time.Instant.ofEpochMilli(exit.timestamp)} ${nameOf(exit.reason)} status=${exit.status} " +
                            "importance=${exit.importance} memoryKb=${exit.pss} ${exit.description.orEmpty()}",
                    )
                }
        }
    }

    internal fun nameOf(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "crash"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native-crash"
        ApplicationExitInfo.REASON_ANR -> "not-responding"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "low-memory"
        ApplicationExitInfo.REASON_SIGNALED -> "signal"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "too-many-resources"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "user"
        ApplicationExitInfo.REASON_EXIT_SELF -> "own-exit"
        else -> "reason-$reason"
    }
}
