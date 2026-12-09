package com.letvtor.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.letvtor.AppViewModel
import com.letvtor.Screen
import kotlinx.coroutines.delay

@Composable
fun App(vm: AppViewModel, onExit: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        if (vm.playback.hasSession) PlayerSurface(vm.playback.engine) else AppBackground()

        when (vm.screen) {
            Screen.SPLASH -> SplashScreen()
            Screen.GRID -> {
                if (vm.playback.hasSession) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.78f)))
                GridScreen(vm, onExit)
            }
            Screen.PLAYER -> PlayerOverlay(vm.playback, vm::playerBack)
            Screen.SETTINGS -> SettingsScreen(vm, onExit)
            Screen.LOGS -> LogsScreen(onBack = { vm.navigate(Screen.SETTINGS) })
            Screen.REPLAY_HUB -> ReplayHubScreen(vm)
            Screen.REPLAY_LIST -> ReplayListScreen(vm)
            Screen.REPLAY_EPISODES -> ReplayEpisodesScreen(vm)
        }

        if (vm.busy) Spinner(Modifier.background(Color.Black.copy(alpha = 0.5f)))

        vm.toast?.let { message ->
            LaunchedEffect(message) {
                delay(3_000)
                vm.showToast(null)
            }
            Label(
                message,
                Palette.textDim,
                13.sp,
                FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Palette.surface)
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            )
        }
    }

    vm.loginService?.let { service ->
        LoginDialog(service, vm.savedCredentials(service), vm::login, vm::dismissLogin)
    }
}

@Composable
private fun SplashScreen() {
    BackHandler {}
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) { Logo(52.sp) }
        Box(Modifier.weight(1f).padding(top = 28.dp), contentAlignment = Alignment.TopCenter) {
            androidx.compose.material3.CircularProgressIndicator(color = Palette.accent)
        }
    }
}
