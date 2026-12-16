package com.lia.ai.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lia.ai.control.ScreenCapture

@Composable
fun LiaApp(vm: LiaViewModel) {
    val context = LocalContext.current
    val activity = context as Activity
    val snackbar = remember { SnackbarHostState() }
    var screen by remember { mutableStateOf(if (vm.hasKey) Screen.VOICE else Screen.API) }

    fun micOk() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    fun notifOk() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    var micGranted by remember { mutableStateOf(micOk()) }
    var notifGranted by remember { mutableStateOf(notifOk()) }
    var startAfterMic by remember { mutableStateOf(false) }
    var codeToSave by remember { mutableStateOf("") }

    // Refresh status whenever the user comes back (e.g. from Android Settings).
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                vm.refreshStatus()
                micGranted = micOk()
                notifGranted = notifOk()
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micGranted = ok
        if (ok && startAfterMic) vm.startListening()
        if (!ok) vm.toast = "Microphone permission is needed for voice. You can still type."
        startAfterMic = false
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        notifGranted = ok
    }
    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        vm.onScreenshotConsent(r.resultCode, if (r.resultCode == Activity.RESULT_OK) r.data else null)
    }
    val saveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.saveToUri(uri, codeToSave)
    }

    // Show the system screen-capture consent dialog when the assistant asks for a screenshot.
    LaunchedEffect(vm.screenshotQuestion) {
        if (vm.screenshotQuestion != null) captureLauncher.launch(ScreenCapture.createConsentIntent(context))
    }
    // Step aside so gestures / screenshots reach the other app.
    LaunchedEffect(vm.minimizeTick) {
        if (vm.minimizeTick > 0) activity.moveTaskToBack(true)
    }
    LaunchedEffect(vm.toast) {
        vm.toast?.let {
            snackbar.showSnackbar(it)
            vm.toast = null
        }
    }

    val onMic: () -> Unit = {
        if (micOk()) {
            vm.toggleVoice()
        } else {
            startAfterMic = true
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    val onSaveCode: (String, String) -> Unit = { lang, code ->
        codeToSave = code
        saveLauncher.launch("lia_code.${extensionFor(lang)}")
    }

    val isTab = screen in listOf(Screen.VOICE, Screen.CHAT, Screen.MEMORY, Screen.SETTINGS)
    BackHandler(enabled = !isTab || screen != Screen.VOICE) {
        screen = when (screen) {
            Screen.API, Screen.PERMISSIONS -> Screen.SETTINGS
            Screen.MEMORY -> Screen.SETTINGS
            else -> Screen.VOICE
        }
    }

    val acc = accentFor(vm.settings.theme)
    Scaffold(
        containerColor = Bg,
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (isTab) {
                NavigationBar(containerColor = BgSoft) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Bg, selectedTextColor = acc.a, indicatorColor = acc.a,
                        unselectedIconColor = TextLo, unselectedTextColor = TextLo
                    )
                    NavigationBarItem(screen == Screen.VOICE, { screen = Screen.VOICE }, { Icon(Icons.Filled.Mic, null) }, label = { Text("Voice") }, colors = colors)
                    NavigationBarItem(screen == Screen.CHAT, { screen = Screen.CHAT }, { Icon(Icons.Filled.Chat, null) }, label = { Text("Chat") }, colors = colors)
                    NavigationBarItem(screen == Screen.MEMORY, { screen = Screen.MEMORY }, { Icon(Icons.Filled.Memory, null) }, label = { Text("Memory") }, colors = colors)
                    NavigationBarItem(screen == Screen.SETTINGS, { screen = Screen.SETTINGS }, { Icon(Icons.Filled.Settings, null) }, label = { Text("Settings") }, colors = colors)
                }
            }
        }
    ) { pad ->
        val m = Modifier.padding(pad)
        when (screen) {
            Screen.VOICE -> VoiceScreen(vm, onMic, m)
            Screen.CHAT -> ChatScreen(vm, onMic, onSaveCode, m)
            Screen.MEMORY -> MemoryScreenHost(vm, m) { screen = Screen.VOICE }
            Screen.SETTINGS -> androidx.compose.foundation.layout.Box(m) { SettingsScreen(vm) { screen = it } }
            Screen.API -> androidx.compose.foundation.layout.Box(m) { ApiScreen(vm) { screen = Screen.SETTINGS } }
            Screen.PERMISSIONS -> androidx.compose.foundation.layout.Box(m) {
                PermissionsScreen(
                    vm, micGranted, notifGranted,
                    requestMic = { startAfterMic = false; micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    requestNotif = { if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                    back = { screen = Screen.SETTINGS }
                )
            }
        }
    }
}

@Composable
private fun MemoryScreenHost(vm: LiaViewModel, modifier: Modifier, back: () -> Unit) {
    androidx.compose.foundation.layout.Box(modifier) { MemoryScreen(vm, back) }
}
