package com.letvtor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.letvtor.AppViewModel
import com.letvtor.BuildConfig
import com.letvtor.Screen
import com.letvtor.core.Dbg
import com.letvtor.model.Service

@Composable
fun SettingsScreen(vm: AppViewModel, onExit: () -> Unit) {
    var confirmReset by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }

    Row(
        Modifier.onBack { vm.navigate(Screen.GRID) }.fillMaxSize().padding(horizontal = 40.dp, vertical = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
    Column(Modifier.width(340.dp).fillMaxHeight().glassPanel().padding(horizontal = 16.dp, vertical = 24.dp)) {
        Label("Paramètres", size = 20.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 20.dp))

        Focusable(vm::toggleHideNews, focusRequester = first) { focused ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (focused) Color.White else Color.Transparent)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Label(
                    "Masquer chaînes d'info",
                    if (focused) Palette.bg else Palette.textDim,
                    15.sp,
                    FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier
                        .size(40.dp, 22.dp)
                        .clip(CircleShape)
                        .background(if (vm.hideNews) Palette.accent else Color.White.copy(alpha = 0.18f))
                        .padding(2.dp),
                    contentAlignment = if (vm.hideNews) Alignment.CenterEnd else Alignment.CenterStart,
                ) {
                    Box(Modifier.size(18.dp).clip(CircleShape).background(if (vm.hideNews) Color.White else Color(0xFF888888)))
                }
            }
        }
        Hint("LCP, BFM TV, CNews, LCI, France Info")
        MenuButton("Logs", { vm.navigate(Screen.LOGS) })
        MenuButton("Réinitialiser les identifiants", { confirmReset = true })
        Hint("Supprime les comptes 6play, TF1+ et RMC+")
        Spacer(Modifier.weight(1f))
        MenuButton("Quitter l'application", onExit, focusedBackground = Palette.accent, focusedText = Color.White)
        MenuButton("Retour", { vm.navigate(Screen.GRID) })
        Label("v${BuildConfig.VERSION_NAME}", Palette.textMuted, 11.sp, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
    }
    Column(Modifier.width(340.dp).glassPanel().padding(horizontal = 16.dp, vertical = 24.dp)) {
        Label("Comptes", size = 20.sp, weight = FontWeight.Bold, modifier = Modifier.padding(start = 16.dp, bottom = 20.dp))
        Service.entries.forEach { service ->
            val connected = service in vm.accounts
            Focusable({ vm.requestLogin(service) }) { focused ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (focused) Color.White else Color.Transparent)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Label(
                        "Compte ${service.label}",
                        if (focused) Palette.bg else Palette.textDim,
                        15.sp,
                        FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Label(
                        if (connected) "Connecté" else "Se connecter",
                        if (connected) Color(0xFF2EAD4B) else if (focused) Palette.bg else Palette.textMuted,
                        12.sp,
                        FontWeight.SemiBold,
                    )
                }
            }
        }
    }
    }
    RequestFocus(first)

    if (confirmReset) {
        Dialog({ confirmReset = false }) {
            val cancel = remember { FocusRequester() }
            Column(
                Modifier
                    .onBack { confirmReset = false }
                    .width(360.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Palette.surface)
                    .padding(28.dp),
            ) {
                Label("Réinitialiser les identifiants ?", size = 18.sp, weight = FontWeight.Bold)
                Label(
                    "Les comptes 6play, TF1+ et RMC+ seront supprimés. Vous devrez vous reconnecter.",
                    Palette.textDim,
                    13.sp,
                    modifier = Modifier.padding(top = 10.dp, bottom = 20.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MenuButton("Annuler", { confirmReset = false }, Modifier.weight(1f), cancel)
                    MenuButton(
                        "Supprimer",
                        {
                            confirmReset = false
                            vm.resetCredentials()
                        },
                        Modifier.weight(1f),
                        focusedBackground = Palette.accent,
                        focusedText = Color.White,
                    )
                }
            }
            RequestFocus(cancel)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Label(text, Palette.textMuted, 11.sp, modifier = Modifier.padding(start = 16.dp, bottom = 12.dp))
}

@Composable
fun LogsScreen(onBack: () -> Unit) {
    val logs by Dbg.logs.collectAsState()
    val back = remember { FocusRequester() }

    Column(Modifier.onBack(onBack).fillMaxSize().padding(24.dp)) {
        Row(Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("Logs (${logs.size})", Palette.accent, 20.sp, FontWeight.Bold, modifier = Modifier.weight(1f))
            MenuButton("Retour", onBack, Modifier.width(110.dp), back)
        }
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(logs) { index, line ->
                Focusable({}) { focused ->
                    Label(
                        line,
                        when {
                            "ERREUR" in line -> Color(0xFFFF6B6B)
                            index == 0 -> Color(0xFF4CD964)
                            focused -> Color.White
                            else -> Palette.textDim
                        },
                        12.sp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                    )
                }
            }
        }
    }
    RequestFocus(back)
}
