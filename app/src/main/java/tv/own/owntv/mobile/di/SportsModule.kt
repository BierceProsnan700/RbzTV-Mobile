package tv.own.owntv.mobile.di

import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import tv.own.owntv.core.sports.RoomWatchData
import tv.own.owntv.core.sports.WatchData
import tv.own.owntv.mobile.sports.GuideMatchData
import tv.own.owntv.mobile.sports.LocalWatchData
import tv.own.owntv.mobile.ui.screens.sports.SportsPlayback
import tv.own.owntv.mobile.ui.screens.sports.SportsSettingsViewModel
import tv.own.owntv.mobile.ui.screens.sports.SportsViewModel

/** Sports Hub: the screens' view-models and what the player knows about a match. Lazy; nothing runs at launch. */
val sportsModule = module {
    singleOf(::SportsPlayback)
    // In place of core's: Sports and "Watch live" then show what the Guide page shows for each channel.
    single<WatchData> {
        LocalWatchData(RoomWatchData(get(), get(), get(), get(), get(), get(), get()), get(), get(), get(), get(), get())
    }
    single { GuideMatchData(get(), get(), get(), androidContext().filesDir.resolve("rbz_teams")) }
    single { tv.own.owntv.mobile.ui.screens.sports.SportProgrammes(get()) }
    viewModel { SportsViewModel(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    viewModel { SportsSettingsViewModel(get(), get(), get(), get(), get(), get(), get()) }
}
