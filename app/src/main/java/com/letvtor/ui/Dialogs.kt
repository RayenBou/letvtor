package com.letvtor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.letvtor.core.Credentials
import com.letvtor.model.Service
import com.letvtor.player.TrackOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val FullScreenDialog = DialogProperties(usePlatformDefaultWidth = false)

@Composable
private fun ClearDim() {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect { window?.setDimAmount(0f) }
}

@Composable
fun OptionsDialog(
    title: String,
    options: List<TrackOption>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismiss, FullScreenDialog) {
        ClearDim()
        val initial = remember { FocusRequester() }
        val initialValue = options.firstOrNull { it.value == selected }?.value ?: options.firstOrNull()?.value
        Box(Modifier.onBack(onDismiss).fillMaxSize().padding(12.dp), contentAlignment = Alignment.BottomEnd) {
            Column(
                Modifier
                    .width(260.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Palette.panel)
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                    .padding(16.dp),
            ) {
                Label(title, size = 16.sp, weight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
                options.forEach { option ->
                    val active = option.value == selected
                    Focusable(
                        onClick = { onSelect(option.value) },
                        focusRequester = if (option.value == initialValue) initial else null,
                    ) { focused ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when {
                                        focused -> Color.White.copy(alpha = 0.12f)
                                        active -> Palette.accentSoft
                                        else -> Color.Transparent
                                    },
                                )
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(if (active) Palette.accent else Color.Transparent)
                                    .border(2.dp, if (active) Palette.accent else Palette.textMuted, CircleShape),
                            )
                            Label(
                                option.label,
                                if (active || focused) Color.White else Palette.textDim,
                                weight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
        RequestFocus(initial, title)
    }
}

@Composable
fun LoginDialog(service: Service, saved: Credentials?, onLogin: suspend (String, String) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismiss, FullScreenDialog) {
        var email by remember { mutableStateOf(saved?.email.orEmpty()) }
        var password by remember { mutableStateOf(saved?.password.orEmpty()) }
        var showPassword by remember { mutableStateOf(false) }
        var busy by remember { mutableStateOf(false) }
        var error by remember { mutableStateOf<String?>(null) }
        val scope = rememberCoroutineScope()
        val emailFocus = remember { FocusRequester() }

        fun submit() {
            if (busy) return
            if (email.isBlank() || password.isEmpty()) {
                error = "Email et mot de passe requis"
                return
            }
            busy = true
            error = null
            scope.launch {
                try {
                    onLogin(email.trim(), password)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    error = e.message ?: "Erreur"
                } finally {
                    busy = false
                }
            }
        }

        Box(
            Modifier.onBack(onDismiss).fillMaxSize().background(Palette.bg.copy(alpha = 0.82f)).padding(top = 16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                Modifier
                    .width(400.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Palette.surface)
                    .padding(horizontal = 32.dp, vertical = 24.dp),
            ) {
                Label("Connexion ${service.label}", size = 20.sp, weight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
                error?.let {
                    Label(
                        it,
                        Palette.accent,
                        13.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Palette.accentSoft)
                            .padding(10.dp),
                    )
                }
                Field(
                    value = email,
                    onChange = { email = it },
                    placeholder = "Email",
                    options = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).focusRequester(emailFocus),
                )
                Row(Modifier.padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Field(
                        value = password,
                        onChange = { password = it },
                        placeholder = "Mot de passe",
                        options = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                        onDone = ::submit,
                        transformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.weight(1f),
                    )
                    Focusable({ showPassword = !showPassword }, Modifier.padding(start = 8.dp)) { focused ->
                        Label(
                            if (showPassword) "Masquer" else "Afficher",
                            Palette.textDim,
                            12.sp,
                            FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color.White.copy(alpha = if (focused) 0.2f else 0.06f))
                                .padding(10.dp),
                        )
                    }
                }
                Focusable(::submit, Modifier.padding(top = 8.dp)) { focused ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (focused) Palette.accent else Color(0xFF8B0000))
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (busy) CircularProgressIndicator(Modifier.size(18.dp), Color.White, strokeWidth = 2.dp)
                        else Label("Se connecter", size = 15.sp, weight = FontWeight.Bold)
                    }
                }
                Focusable(onDismiss, Modifier.padding(top = 8.dp)) { focused ->
                    Label(
                        "Annuler",
                        Palette.textDim,
                        13.sp,
                        align = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = if (focused) 0.1f else 0f))
                            .padding(vertical = 10.dp),
                    )
                }
            }
        }
        RequestFocus(emailFocus)
    }
}

@Composable
fun Field(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    options: KeyboardOptions,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
    transformation: VisualTransformation = VisualTransformation.None,
) {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Palette.text, fontSize = 14.sp),
        cursorBrush = SolidColor(Palette.accent),
        keyboardOptions = options,
        keyboardActions = KeyboardActions(
            onNext = { focusManager.moveFocus(FocusDirection.Down) },
            onDone = {
                keyboard?.hide()
                onDone()
            },
            onSearch = {
                keyboard?.hide()
                focusManager.moveFocus(FocusDirection.Down)
            },
        ),
        visualTransformation = transformation,
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            // A text field swallows the D-pad: hand vertical moves back to focus navigation
            .onPreviewKeyEvent { event ->
                val direction = when (event.key) {
                    Key.DirectionDown -> FocusDirection.Down
                    Key.DirectionUp -> FocusDirection.Up
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
                true
            },
        decorationBox = { inner ->
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .fillMaxWidth()
                    .background(Palette.bg)
                    .border(1.5.dp, if (focused) Color.White else Color.White.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
                    .padding(12.dp),
            ) {
                if (value.isEmpty()) Label(placeholder, Palette.textMuted)
                inner()
            }
        },
    )
}
