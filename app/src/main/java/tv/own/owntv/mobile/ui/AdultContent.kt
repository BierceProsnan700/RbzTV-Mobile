package tv.own.owntv.mobile.ui

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import tv.own.owntv.core.database.entity.ProfileEntity

/**
 * Whether the adult folders of the playlists are shown: not until the user says so in Settings, and never to a kids
 * profile. Core only asks whether the profile is a kids one; AdultContentTransform (app/build.gradle.kts) has its
 * search and its Home ask [hides] instead.
 */
object AdultContent {
    private const val PREFS = "rbztv"
    private const val KEY = "adult_content"
    private val state = MutableStateFlow(false)
    val shown: StateFlow<Boolean> = state

    fun start(context: Context) {
        state.value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun show(context: Context, on: Boolean) {
        state.value = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }

    @JvmStatic
    fun hides(profile: ProfileEntity?): Boolean = profile?.isKids == true || !state.value

    /** [hides] as the profile and the setting change. */
    fun hiddenFor(profile: Flow<ProfileEntity?>): Flow<Boolean> = combine(profile, state) { p, _ -> hides(p) }.distinctUntilChanged()
}
