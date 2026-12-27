package tv.own.owntv.mobile.playlist

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest
import tv.own.owntv.core.i18n.AppLocale
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.mobile.R

/**
 * Keeps the app alive while playlists sync, with a notification, so leaving it does not start them over.
 *
 * Core syncs the guide as a foreground service and the playlists as plain background work, which the phone
 * may stop as soon as the app is off screen.
 */
object SyncKeeper {
    private const val WORK = "rbztv-sync-keeper"

    /** Whether a playlist is being synced now. One waiting for the network or for its next try is not. */
    fun running(context: Context): Flow<Boolean> = WorkManager.getInstance(context)
        .getWorkInfosByTagFlow(CatalogSyncScheduler.TAG_CATALOG_SYNC)
        .map { works -> works.any { it.state == WorkInfo.State.RUNNING } }
        .distinctUntilChanged()

    suspend fun watch(context: Context) = running(context).filter { it }.collect {
        WorkManager.getInstance(context)
            .enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<SyncKeeperWorker>().build())
    }

    /** Returns once [running] has been false for [quietMs]: one playlist follows another. */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal suspend fun awaitQuiet(running: Flow<Boolean>, quietMs: Long) {
        running.transformLatest { busy -> if (!busy) { delay(quietMs); emit(Unit) } }.first()
    }
}

/** The work behind [SyncKeeper]: it only holds the foreground service while the playlists sync. */
class SyncKeeperWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val context = applicationContext
        val text = AppLocale.wrap(context, LocaleStore.from(context).readBlocking())
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(
            NotificationChannel(CHANNEL, text.getString(R.string.sync_progress_syncing), NotificationManager.IMPORTANCE_LOW)
                .apply { setShowBadge(false) },
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.owntv_notification)
            .setContentTitle(text.getString(R.string.sync_progress_syncing))
            .setContentText(text.getString(R.string.app_name))
            .setContentIntent(
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                    android.app.PendingIntent.getActivity(context, 0, it, android.app.PendingIntent.FLAG_IMMUTABLE)
                },
            )
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setProgress(0, 0, true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION, notification)
        }
    }

    override suspend fun doWork(): Result {
        // Android refuses it to an app already off screen: the sync then goes on as plain work, as before.
        try {
            setForeground(getForegroundInfo())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.success()
        }
        SyncKeeper.awaitQuiet(SyncKeeper.running(applicationContext), QUIET_MS)
        return Result.success()
    }

    private companion object {
        const val CHANNEL = "rbztv_playlist_sync"
        const val NOTIFICATION = 5301
        const val QUIET_MS = 3_000L
    }
}
