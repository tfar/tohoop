package io.github.tfar.tohoop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.dataModule
import io.github.tfar.tohoop.core.ui.ProvideMotion
import io.github.tfar.tohoop.feature.lists.listsModule
import io.github.tfar.tohoop.feature.onboarding.OnboardingScreen
import io.github.tfar.tohoop.feature.onboarding.onboardingModule
import io.github.tfar.tohoop.feature.people.peopleModule
import io.github.tfar.tohoop.feature.settings.settingsModule
import io.github.tfar.tohoop.feature.stats.statsModule
import io.github.tfar.tohoop.feature.tasks.QuickAddScreen
import io.github.tfar.tohoop.feature.tasks.tasksModule
import io.github.tfar.tohoop.main.MainScreen
import io.github.tfar.tohoop.resources.Res
import io.github.tfar.tohoop.resources.app_name
import io.github.tfar.tohoop.resources.app_tagline
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module
import kotlin.uuid.Uuid

/** Koin modules shared by all platforms. Entry points add their platform modules. */
public fun sharedModules(): List<Module> =
    listOf(
        dataModule(),
        onboardingModule(),
        listsModule(),
        tasksModule(),
        peopleModule(),
        statsModule(),
        settingsModule(),
        module { single { AppRequests() } },
    )

/** Root composable of the app. Both app entry modules show it. Koin must be started. */
@Composable
public fun App() {
    TohoopTheme {
        val deviceSettings = koinInject<DeviceSettings>()
        val reduceMotion by deviceSettings.reduceMotion.collectAsStateWithLifecycle(initialValue = false)
        ProvideMotion(reduceMotion) { AppContent() }
    }
}

/**
 * The quick add screen alone (ADR-0030): Android share and quick add widget, desktop tray.
 * Koin must be started. Each call gets a new screen state, so a reopened window starts empty.
 */
@Composable
public fun QuickAddApp(
    text: String,
    onClose: () -> Unit,
    /** "Add by voice" (ADR-0049). */
    startVoice: Boolean = false,
) {
    TohoopTheme {
        val deviceSettings = koinInject<DeviceSettings>()
        val reduceMotion by deviceSettings.reduceMotion.collectAsStateWithLifecycle(initialValue = false)
        val key = remember { Uuid.random().toString() }
        ProvideMotion(reduceMotion) {
            QuickAddScreen(koinViewModel(key = key) { parametersOf(text) }, onClose, startVoice)
        }
    }
}

/** The screen for the session state. */
@Composable
private fun AppContent() {
    run {
        val sessions = koinInject<SessionManager>()
        val state by sessions.state.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()
        LaunchedEffect(sessions) { sessions.open() }
        when (val s = state) {
            SessionState.Loading -> {
                LoadingScreen()
            }

            // A missing app password needs a new login (for example after a restore from backup).
            SessionState.NotConnected, is SessionState.CredentialsMissing -> {
                OnboardingScreen()
            }

            // One more shared folder (ADR-0017): the user can go back to the connected ones.
            SessionState.AddingFolder -> {
                // A fresh onboarding each time: the key gives a new ViewModel.
                val key = remember { Uuid.random().toString() }
                OnboardingScreen(
                    koinViewModel(key = key),
                    onCancel = { scope.launch { sessions.folders.cancelAdding() } },
                )
            }

            // Each folder has its own navigation: lists of one folder do not exist in another.
            is SessionState.Connected -> {
                key(s.account.localId) { MainScreen(s) }
            }
        }
    }
}

@Composable
private fun LoadingScreen() {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(Res.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(Res.string.app_tagline),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            CircularProgressIndicator()
        }
    }
}
