package io.github.tfar.tohoop.feature.settings

import io.github.tfar.tohoop.core.data.AppVersion
import io.github.tfar.tohoop.core.data.DeviceSettings
import io.github.tfar.tohoop.core.data.DownloadFolder
import io.github.tfar.tohoop.core.data.DownloadSink
import io.github.tfar.tohoop.core.data.PlatformInfo
import io.github.tfar.tohoop.core.data.Sha256
import io.github.tfar.tohoop.core.data.UpdateChecker
import io.github.tfar.tohoop.core.data.UpdateCrypto
import io.github.tfar.tohoop.core.data.UpdateTarget
import io.github.tfar.tohoop.core.model.LicenseCatalog
import io.github.tfar.tohoop.core.model.LicenseInfo
import io.github.tfar.tohoop.core.model.ThirdPartyLibrary
import io.github.tfar.tohoop.core.testing.FakeClock
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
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

/**
 * The About screen lists version, system and every shipped library (ADR-0026).
 *
 * Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AboutViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val apache = LicenseInfo("Apache License 2.0", "https://www.apache.org/licenses/LICENSE-2.0")
    private val mit = LicenseInfo("MIT License", "https://opensource.org/license/mit")
    private val catalog =
        LicenseCatalog {
            listOf(
                ThirdPartyLibrary("org.slf4j", "slf4j-api", "2.0.20", listOf(mit)),
                ThirdPartyLibrary("io.ktor", "ktor-client-core", "3.4.0", listOf(apache)),
                ThirdPartyLibrary("androidx.core", "core", "1.17.0", listOf(apache)),
            )
        }

    /** Never contacted: the About screen only reads the installed version. */
    private val updates =
        UpdateChecker(
            HttpClient(MockEngine { respondError(HttpStatusCode.NotFound) }),
            object : UpdateCrypto {
                override fun verifyEd25519(
                    publicKey: ByteArray,
                    data: ByteArray,
                    signature: ByteArray,
                ) = false

                override fun sha256() =
                    object : Sha256 {
                        override fun update(
                            bytes: ByteArray,
                            length: Int,
                        ) = Unit

                        override fun hex() = ""
                    }
            },
            DeviceSettings.InMemory(),
            FakeClock(),
            UpdateTarget(AppVersion(0, 4, 0), ".apk"),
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
                ) = to

                override fun delete(name: String) = Unit
            },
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
    fun showsVersionSystemAndSortedLibraries() =
        runTest(dispatcher) {
            val vm = AboutViewModel(catalog, updates, PlatformInfo("Android", "17"))
            advanceUntilIdle()
            val state = vm.state.value
            assertEquals("0.4.0", state.version)
            assertEquals("Android 17", state.system)
            assertEquals(1, state.syncFormat)
            assertEquals(3, state.libraryCount)
            assertEquals(
                listOf("androidx.core:core", "io.ktor:ktor-client-core", "org.slf4j:slf4j-api"),
                state.libraries.map { it.name },
            )
        }

    @Test
    fun searchMatchesNamesAndLicenses() =
        runTest(dispatcher) {
            val vm = AboutViewModel(catalog, updates, PlatformInfo("macOS", ""))
            vm.onQueryChange("ktor")
            advanceUntilIdle()
            assertEquals(
                listOf("io.ktor:ktor-client-core"),
                vm.state.value.libraries
                    .map { it.name },
            )
            vm.onQueryChange(" mit ")
            advanceUntilIdle()
            assertEquals(
                listOf("org.slf4j:slf4j-api"),
                vm.state.value.libraries
                    .map { it.name },
            )
            assertEquals(3, vm.state.value.libraryCount, "the count is always the whole list")
            assertEquals("macOS", vm.state.value.system, "no trailing space without an OS version")
        }
}
