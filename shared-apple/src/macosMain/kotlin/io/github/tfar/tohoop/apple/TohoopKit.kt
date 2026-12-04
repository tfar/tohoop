package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.AppVersion
import io.github.tfar.tohoop.core.data.AttachmentPlatform
import io.github.tfar.tohoop.core.data.CoroutineFolderUploadScheduler
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.FolderUploadScheduler
import io.github.tfar.tohoop.core.data.ReminderController
import io.github.tfar.tohoop.core.data.ReminderScheduler
import io.github.tfar.tohoop.core.data.SessionManager
import io.github.tfar.tohoop.core.data.SessionState
import io.github.tfar.tohoop.core.data.SummaryScheduler
import io.github.tfar.tohoop.core.data.SyncTrigger
import io.github.tfar.tohoop.core.data.UpdateTarget
import io.github.tfar.tohoop.core.data.dataModule
import io.github.tfar.tohoop.core.data.macosDataModule
import io.github.tfar.tohoop.core.model.LicenseCatalog
import io.github.tfar.tohoop.core.model.TaskId
import io.github.tfar.tohoop.feature.lists.AllTasksUiState
import io.github.tfar.tohoop.feature.lists.AllTasksViewModel
import io.github.tfar.tohoop.feature.lists.FolderSource
import io.github.tfar.tohoop.feature.lists.FolderStatusUiState
import io.github.tfar.tohoop.feature.lists.ListsUiState
import io.github.tfar.tohoop.feature.lists.ListsViewModel
import io.github.tfar.tohoop.feature.lists.listsModule
import io.github.tfar.tohoop.feature.lists.overviewSources
import io.github.tfar.tohoop.feature.onboarding.OnboardingUiState
import io.github.tfar.tohoop.feature.onboarding.OnboardingViewModel
import io.github.tfar.tohoop.feature.onboarding.onboardingModule
import io.github.tfar.tohoop.feature.people.PeopleUiState
import io.github.tfar.tohoop.feature.people.PeopleViewModel
import io.github.tfar.tohoop.feature.people.peopleModule
import io.github.tfar.tohoop.feature.settings.AboutUiState
import io.github.tfar.tohoop.feature.settings.AboutViewModel
import io.github.tfar.tohoop.feature.settings.SettingsUiState
import io.github.tfar.tohoop.feature.settings.SettingsViewModel
import io.github.tfar.tohoop.feature.settings.settingsModule
import io.github.tfar.tohoop.feature.stats.StatsUiState
import io.github.tfar.tohoop.feature.stats.StatsViewModel
import io.github.tfar.tohoop.feature.stats.statsModule
import io.github.tfar.tohoop.feature.tasks.ListDetailUiState
import io.github.tfar.tohoop.feature.tasks.ListDetailViewModel
import io.github.tfar.tohoop.feature.tasks.QuickAddUiState
import io.github.tfar.tohoop.feature.tasks.QuickAddViewModel
import io.github.tfar.tohoop.feature.tasks.TimerBarState
import io.github.tfar.tohoop.feature.tasks.TimerViewModel
import io.github.tfar.tohoop.feature.tasks.UndoUiState
import io.github.tfar.tohoop.feature.tasks.tasksModule
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.core.Koin
import org.koin.core.module.Module
import org.koin.core.parameter.parametersOf
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/**
 * Entry point of the shared code for the SwiftUI app (ADR-0033). Create one at app start.
 * [screens] creates the ViewModels of the screens.
 */
public class TohoopKit(
    platform: ApplePlatform,
) {
    // The composition root picks the dispatchers, as the desktop entry point does.
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // SwiftUI reads state on the main thread.
    private val main = Dispatchers.Main.immediate
    private val koin: Koin = koinApplication { modules(appleModules(platform, background)) }.koin

    public val sessions: SessionManager = koin.get()

    /** The session state for the root view: loading, onboarding or connected. */
    public val sessionState: FlowWatcher<SessionState> = FlowWatcher(sessions.state, main)

    public val settings: DeviceSettings = koin.get()

    /** The shared folders, for the folder menu (ADR-0017). */
    public val folders: FlowWatcher<FolderList> =
        FlowWatcher(
            sessions.folderList.map(::FolderList).stateIn(background, SharingStarted.Eagerly, FolderList(emptyList())),
            main,
        )

    /** One folder or the merged overview (ADR-0032), with the same rule as the Compose app. */
    public val overview: FlowWatcher<Overview> =
        FlowWatcher(
            combine(
                overviewSources(sessions.folderList, settings.allFolders, sessions::allSessions),
                settings.allFolders,
                ::Overview,
            ).stateIn(background, SharingStarted.Eagerly, Overview(null, false)),
            main,
        )

    /** Undo, redo and pending deletes of the shown folder (ADR-0036). */
    public val undo: UndoControl = UndoControl(sessions, background, main)

    /** One [Screen] per call; Swift closes it when the view goes away. */
    public val screens: Screens = Screens(koin, main)

    /** The timer bar of the chore time tracker (ADR-0053). */
    public fun timer(session: SessionState.Connected): Screen<TimerViewModel, TimerBarState> =
        Screen.of(main, { koin.get { parametersOf(session) } }) { it.state }

    /** Personal reminders of this person (ADR-0044); AppWork refreshes them every minute. */
    private val reminders: ReminderController by lazy {
        ReminderController(sessions::allSessions, koin.get(), koin.get(), koin.get(), koin.get())
    }

    /** Loads the stored folders and starts the work of the running app. Call once at start. */
    public fun start() {
        background.launch { sessions.open() }
        AppWork(
            sessions,
            settings,
            koin.get(),
            koin.get(),
            koin.get(),
            koin.get(),
            koin.get(),
            reminders,
        ).start(background)
    }

    /** "Done" from a reminder notification (ADR-0044). */
    public fun reminderDone(
        folder: String,
        task: String,
    ) {
        background.launch { reminders.done(folder, TaskId(task)) }
    }

    /** "Snooze" from a reminder notification: again in an hour (ADR-0044). */
    public fun reminderSnooze(key: String) {
        background.launch { reminders.snooze(key) }
    }

    /** Household pause and sync details of the overview (ADR-0047, ADR-0050). */
    public fun folderStatus(screen: ListsViewModel): FlowWatcher<FolderStatusUiState> =
        FlowWatcher(screen.status.state, main)

    /** Shows the active folder alone and switches to [localId] (ADR-0017). */
    public fun switchFolder(localId: String) {
        background.launch {
            settings.setAllFolders(false)
            sessions.folders.switchTo(localId)
        }
    }

    /**
     * Shows [localId] as the active folder, but keeps the merged overview (ADR-0032): a list of
     * another folder opens in its own folder, as in the Compose app.
     */
    public fun activateFolder(localId: String) {
        background.launch { sessions.folders.switchTo(localId) }
    }

    /** Turns the merged overview of all folders on or off (ADR-0032). */
    public fun showAllFolders(enabled: Boolean) {
        background.launch { settings.setAllFolders(enabled) }
    }

    /** Starts or cancels adding one more shared folder (ADR-0017). */
    public fun addingFolder(adding: Boolean) {
        background.launch { if (adding) sessions.folders.startAdding() else sessions.folders.cancelAdding() }
    }

    /** Device settings for the Swift app: keep running when the window closes (ADR-0025). */
    public val keepRunning: FlowWatcher<KotlinBooleanBox> =
        FlowWatcher(
            settings.keepRunningInTray
                .map(
                    ::KotlinBooleanBox,
                ).stateIn(background, SharingStarted.Eagerly, KotlinBooleanBox(true)),
            main,
        )

    /** Syncs all folders now, for the Sync now command. */
    public fun syncNow() {
        background.launch { sessions.allSessions().forEach { it.coordinator.sync(SyncTrigger.MANUAL) } }
    }
}

/** Creates the ViewModel of each screen. Get it from [TohoopKit.screens]. */
public class Screens internal constructor(
    internal val koin: Koin,
    internal val main: CoroutineDispatcher,
) {
    public fun onboarding(): Screen<OnboardingViewModel, OnboardingUiState> =
        Screen.of(main, { koin.get() }) { it.state }

    public fun lists(folders: List<FolderSource>): Screen<ListsViewModel, ListsUiState> =
        Screen.of(main, { koin.get { parametersOf(folders) } }) { it.state }

    /** All open tasks of the shown folders (ADR-0035). */
    public fun allTasks(folders: List<FolderSource>): Screen<AllTasksViewModel, AllTasksUiState> =
        Screen.of(main, { koin.get { parametersOf(folders) } }) { it.state }

    public fun listDetail(
        session: SessionState.Connected,
        listId: String,
    ): Screen<ListDetailViewModel, ListDetailUiState> =
        Screen.of(main, { koin.get { parametersOf(session, listId) } }) { it.state }

    public fun quickAdd(text: String): Screen<QuickAddViewModel, QuickAddUiState> =
        Screen.of(main, { koin.get { parametersOf(text) } }) { it.state }

    public fun people(session: SessionState.Connected): Screen<PeopleViewModel, PeopleUiState> =
        Screen.of(main, { koin.get { parametersOf(session) } }) { it.state }

    public fun stats(session: SessionState.Connected): Screen<StatsViewModel, StatsUiState> =
        Screen.of(main, { koin.get { parametersOf(session) } }) { it.state }

    public fun settings(): Screen<SettingsViewModel, SettingsUiState> = Screen.of(main, { koin.get() }) { it.state }

    public fun about(): Screen<AboutViewModel, AboutUiState> = Screen.of(main, { koin.get() }) { it.state }

    /** Whether the list detail is syncing, for its progress indicator. */
    public fun syncing(screen: ListDetailViewModel): FlowWatcher<Boolean> = FlowWatcher(screen.syncing, main)

    /** Whether undo and redo are possible (ADR-0036), for the Edit menu. */
    public fun undo(screen: ListDetailViewModel): FlowWatcher<UndoUiState> = FlowWatcher(screen.undo, main)
}

private fun appleModules(
    platform: ApplePlatform,
    background: CoroutineScope,
): List<Module> =
    listOf(
        dataModule(),
        platform.dataDirectory
            ?.let { macosDataModule(platform.updateCrypto, it, testCredentials = platform.testCredentials) }
            ?: macosDataModule(platform.updateCrypto),
        onboardingModule(),
        listsModule(),
        tasksModule(),
        peopleModule(),
        statsModule(),
        settingsModule(),
        module {
            single { platform.urlOpener }
            single { platform.summaryNotifier }
            single { platform.reminderNotifier }
            // Reminders show while the app runs, as on desktop (ADR-0044).
            single { ReminderScheduler { } }
            // The app refreshes the summary while it runs, as on desktop (ADR-0013, option E1).
            single { SummaryScheduler { } }
            // The native app is the macOS DMG of each release (ADR-0014, ADR-0033).
            single { UpdateTarget(AppVersion.parse(platform.appVersion) ?: AppVersion(0, 0, 0), assetSuffix = ".dmg") }
            // The libraries of this framework, from the build (ADR-0026).
            single { LicenseCatalog { GENERATED_LICENSES } }
            single { AttachmentPlatform(get(), platform.imageShrinker, Dispatchers.IO) }
            single { platform.updateInstaller }
            // Local changes go up after the send delay while the app runs, as on desktop.
            single<FolderUploadScheduler> {
                CoroutineFolderUploadScheduler(background) { folder ->
                    get<SessionManager>()
                        .allSessions()
                        .firstOrNull { it.account.localId == folder }
                        ?.coordinator
                        ?.sync(SyncTrigger.LOCAL_CHANGES)
                }
            }
        },
    )

/** A Boolean that Swift can observe: FlowWatcher needs an object type. */
public data class KotlinBooleanBox(
    val value: Boolean,
)
