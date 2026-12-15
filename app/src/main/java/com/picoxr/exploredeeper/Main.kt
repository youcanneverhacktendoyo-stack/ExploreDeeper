package com.picoxr.exploredeeper

import com.picoxr.exploredeeper.audio.BgmPlayer
import com.picoxr.exploredeeper.content.ExploreDeeperSceneFactory
import com.picoxr.exploredeeper.content.HomeStage
import com.picoxr.exploredeeper.content.MainMenuStage
import com.picoxr.exploredeeper.game.LeaderboardRepository
import com.picoxr.exploredeeper.game.PreferencesLeaderboardRepository
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import android.app.Activity
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

private enum class AppStage { MENU, PLAY, SURVEY }

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage {
            val context = LocalContext.current
            // Debug-only deep link used by the runtime visual-review harness:
            // adb shell am start ... --ez autoPlay true skips the menu while
            // leaving release builds on the normal menu path.
            val autoPlay = remember(context) {
                val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
                val enabled = debuggable && (context as? Activity)?.intent?.getBooleanExtra("autoPlay", false) == true
                android.util.Log.i("ExploreChristmas", "autoPlay=$enabled")
                enabled
            }
            val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            val autoSurvey = autoPlay && debuggable &&
                (context as? Activity)?.intent?.getBooleanExtra("surveyTools", false) == true
            var stage by remember { mutableStateOf(when {
                autoSurvey -> AppStage.SURVEY
                autoPlay -> AppStage.PLAY
                else -> AppStage.MENU
            }) }
            val leaderboard: LeaderboardRepository = remember { PreferencesLeaderboardRepository(context) }
            // One shared scene factory for the app lifetime: leaving and re-entering the run
            // must not re-decode the 1K PBR texture sets or orphan their GPU resources.
            val sceneFactory = remember { ExploreDeeperSceneFactory(context.applicationContext) }
            // Global looping BGM shared by the menu and the run stage. It is a plain
            // non-positional MediaPlayer loop so the menu has music too, unlike the
            // positional SDK ambience rig that only exists inside HomeStage.
            val bgm = remember { BgmPlayer(context.applicationContext) }
            var musicOn by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) { bgm.start() }
            LaunchedEffect(musicOn) { bgm.setEnabled(musicOn) }
            DisposableEffect(Unit) { onDispose { bgm.close() } }
            PicoTheme {
                when (stage) {
                    AppStage.MENU -> MainMenuStage(
                        leaderboard = leaderboard,
                        musicOn = musicOn,
                        onToggleMusic = { musicOn = !musicOn },
                        onPlay = { stage = AppStage.PLAY },
                        onSurvey = if (debuggable) ({ stage = AppStage.SURVEY }) else null,
                    )
                    AppStage.PLAY, AppStage.SURVEY -> HomeStage(
                        sceneFactory = sceneFactory,
                        practiceRun = stage == AppStage.SURVEY,
                        musicOn = musicOn,
                        onToggleMusic = { musicOn = !musicOn },
                        onExit = { stage = AppStage.MENU },
                    )
                }
            }
        }
    }
