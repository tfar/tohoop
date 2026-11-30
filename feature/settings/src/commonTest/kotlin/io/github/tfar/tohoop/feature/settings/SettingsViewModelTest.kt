package io.github.tfar.tohoop.feature.settings

import io.github.tfar.tohoop.core.data.AppVersion
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.DownloadFolder
import io.github.tfar.tohoop.core.data.DownloadSink
import io.github.tfar.tohoop.core.data.PlatformInfo
import io.github.tfar.tohoop.core.data.SendDelay
import io.github.tfar.tohoop.core.data.Sha256
import io.github.tfar.tohoop.core.data.SyncFrequency
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.data.UpdateCrypto
import io.github.tfar.tohoop.core.data.UpdateTarget
import io.github.tfar.tohoop.core.testing.FakeClock
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val settings = DeviceSettings.InMemory()
    private val installed = mutableListOf<String>()
    private var signatureValid = true
    private val hash = "a".repeat(64)
    private val base = "https://github.com/tfar/tohoop-releases/releases/download/v2.0.0"

    /** Accepts or refuses every signature; every file hashes to [hash]. */
    private val crypto =
        object : UpdateCrypto {
            override fun verifyEd25519(
                publicKey: ByteArray,
                data: ByteArray,
                signature: ByteArray,
            ) = signatureValid

            override fun sha256() =
                object : Sha256 {
                    override fun update(
                        bytes: ByteArray,
                        length: Int,
                    ) = Unit

                    override fun hex() = hash
                }
        }

    private val folder =
        object : DownloadFolder {
            override fun create(name: String) =
                object : DownloadSink {
                    override fun write(
                        bytes: ByteArray,
                        length: Int,
                    ) = Unit

                    override fun close() = Unit
                }

            override fun rename(
                from: String,
                to: String,
            ) = "/downloads/$to"

            override fun delete(name: String) = Unit
        }

    private fun asset(
        name: String,
        size: Int,
    ) = """{"name":"$name","browser_download_url":"$base/$name","size":$size}"""

    private val release =
        """{"tag_name":"v2.0.0","assets":[${asset(
            "Tohoop-2.0.0.apk",
            3,
        )},${asset("SHA256SUMS", 1)},${asset("SHA256SUMS.sig", 1)}]}"""

    private val checker =
        UpdateChecker(
            HttpClient(
                MockEngine.create {
                    // Run requests on the test dispatcher, so advanceUntilIdle() waits for them.
                    dispatcher = this@SettingsViewModelTest.dispatcher
                    addHandler { request ->
                        val url = request.url.toString()
                        when {
                            url.endsWith("/latest") -> {
                                respond(release)
                            }

                            url.endsWith("/SHA256SUMS") -> {
                                respond("$hash  Tohoop-2.0.0.apk\n")
                            }

                            url.endsWith(".sig") -> {
                                respond("sig")
                            }

                            else -> {
                                respond("apk")
                            }
                        }
                    }
                },
            ),
            crypto,
            settings,
            FakeClock(),
            UpdateTarget(AppVersion(1, 0, 0), ".apk"),
            folder,
        )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun switchesChangeTheDeviceSettings() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(settings, checker, PlatformInfo("Android")) { installed += it }
            advanceUntilIdle()
            assertEquals(
                SettingsUiState("1.0.0", checkForUpdates = true, cleanupOldFiles = false),
                viewModel.state.value,
            )
            viewModel.onCheckForUpdates(false)
            viewModel.onCleanupOldFiles(true)
            advanceUntilIdle()
            assertEquals(false, viewModel.state.value.checkForUpdates)
            assertEquals(true, viewModel.state.value.cleanupOldFiles)
            viewModel.onReduceMotion(true)
            advanceUntilIdle()
            assertEquals(true, viewModel.state.value.reduceMotion)
            assertEquals(true, settings.reduceMotion.value)
        }

    @Test
    fun theTraySettingShowsOnlyWhereATrayExists() =
        runTest(dispatcher) {
            val phone = SettingsViewModel(settings, checker, PlatformInfo("Android")) { installed += it }
            advanceUntilIdle()
            assertEquals(null, phone.state.value.keepRunningInTray)

            val desktop = SettingsViewModel(settings, checker, PlatformInfo("macOS", "26", supportsTray = true)) { }
            advanceUntilIdle()
            assertEquals(true, desktop.state.value.keepRunningInTray, "on by default")
            desktop.onKeepRunningInTray(false)
            advanceUntilIdle()
            assertEquals(false, desktop.state.value.keepRunningInTray)
        }

    @Test
    fun syncChoicesChangeTheDeviceSettings() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(settings, checker, PlatformInfo("Android")) { installed += it }
            advanceUntilIdle()
            assertEquals(SyncSettingsUi(), viewModel.state.value.sync, "defaults: normal, on battery on demand, 30 s")
            viewModel.onSyncFrequency(SyncFrequency.RARELY)
            viewModel.onBatteryOnlyOnDemand(false)
            viewModel.onSendDelay(SendDelay.MINUTES_5)
            advanceUntilIdle()
            assertEquals(SyncSettingsUi(SyncFrequency.RARELY, false, SendDelay.MINUTES_5), viewModel.state.value.sync)
            assertEquals(SyncFrequency.RARELY, settings.syncFrequency.value)
        }

    @Test
    fun checkDownloadAndInstall() =
        runTest(dispatcher) {
            val viewModel = SettingsViewModel(settings, checker, PlatformInfo("Android")) { installed += it }
            viewModel.onCheckNow()
            advanceUntilIdle()
            val available = assertIs<UpdateStatus.Available>(viewModel.state.value.update)
            assertEquals(AppVersion(2, 0, 0), available.update.version)
            viewModel.onInstall(available.update)
            advanceUntilIdle()
            assertEquals(UpdateStatus.Installing, viewModel.state.value.update)
            assertEquals(listOf("/downloads/Tohoop-2.0.0.apk"), installed)
        }

    @Test
    fun aBadSignatureNeverInstalls() =
        runTest(dispatcher) {
            signatureValid = false
            val viewModel = SettingsViewModel(settings, checker, PlatformInfo("Android")) { installed += it }
            viewModel.onCheckNow()
            advanceUntilIdle()
            assertEquals(UpdateStatus.Untrusted, viewModel.state.value.update)
            assertEquals(emptyList(), installed)
        }
}
