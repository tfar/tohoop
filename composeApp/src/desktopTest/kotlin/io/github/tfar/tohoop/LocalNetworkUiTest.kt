package io.github.tfar.tohoop

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import io.github.tfar.tohoop.core.data.JoinAs
import io.github.tfar.tohoop.core.data.PersonLookup
import io.github.tfar.tohoop.core.data.RepositoryConnector
import io.github.tfar.tohoop.core.data.RepositorySetup
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.ui.LocalLocalNetworkPermission
import io.github.tfar.tohoop.core.ui.LocalNetworkPermission
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.github.tfar.tohoop.core.webdav.NextcloudLogin
import io.github.tfar.tohoop.feature.onboarding.OnboardingScreen
import io.github.tfar.tohoop.feature.onboarding.OnboardingViewModel
import io.github.tfar.tohoop.feature.onboarding.UrlOpener
import io.github.tfar.tohoop.ui.theme.TohoopTheme
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import java.util.Locale
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The onboarding asks for the local network permission (Android 17, ADR-0012) before the
 * login. Same approved experimental test APIs as MainFlowUiTest.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalCoroutinesApi::class)
class LocalNetworkUiTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private lateinit var originalLocale: Locale
    private val loginRequests = mutableListOf<String>()

    /** A permission that is needed for [localHost] only and answers prompts with [grant]. */
    private class FakePermission(
        private val localHost: String,
        private val grant: Boolean,
    ) : LocalNetworkPermission {
        var prompts = 0

        override suspend fun isNeededFor(host: String): Boolean = host == localHost

        override suspend fun request(): Boolean {
            prompts++
            return grant
        }
    }

    private val connector =
        object : RepositoryConnector {
            override suspend fun connect(
                account: NextcloudAccount,
                path: String,
                joinAs: JoinAs,
            ) = error("Not reached in this test")

            override suspend fun findPerson(
                account: NextcloudAccount,
                path: String,
                code: String,
                expectedUser: UserId?,
            ): PersonLookup = error("Not reached in this test")

            override suspend fun usedAvatars(
                account: NextcloudAccount,
                path: String,
            ): Set<String> = error("Not reached in this test")
        }

    // The server refuses the login start: the test only checks that the login started.
    private val http =
        HttpClient(
            MockEngine { request ->
                loginRequests += request.url.encodedPath
                respondError(HttpStatusCode.ServiceUnavailable)
            },
        )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.ENGLISH)
    }

    @AfterTest
    fun tearDown() {
        Locale.setDefault(originalLocale)
        Dispatchers.resetMain()
    }

    private fun ComposeUiTest.showOnboarding(permission: LocalNetworkPermission) {
        val viewModel = OnboardingViewModel(NextcloudLogin(http), RepositorySetup(http), connector, UrlOpener { })
        setContent {
            CompositionLocalProvider(LocalLocalNetworkPermission provides permission) {
                TohoopTheme { OnboardingScreen(viewModel) }
            }
        }
    }

    private fun ComposeUiTest.submit(address: String) {
        onNodeWithText("Nextcloud server address").performTextInput(address)
        onNodeWithText("Continue").performClick()
        waitForIdle()
    }

    @Test
    fun notNowShowsWhyTheServerCannotBeReached() =
        runComposeUiTest {
            val permission = FakePermission("192.168.1.10", grant = true)
            showOnboarding(permission)
            submit("192.168.1.10")
            onNodeWithText("Access to your local network").assertIsDisplayed()
            onNodeWithText("Not now").performClick()
            waitForIdle()
            onNodeWithText("cannot reach a server on your local network", substring = true).assertIsDisplayed()
            assertEquals(0, permission.prompts)
            assertEquals(emptyList(), loginRequests)
        }

    @Test
    fun grantedPermissionStartsTheLogin() =
        runComposeUiTest {
            val permission = FakePermission("nas.local", grant = true)
            showOnboarding(permission)
            submit("nas.local")
            // The dialog's button has the same text as the screen's button: the dialog is last.
            onAllNodesWithText("Continue")[1].performClick()
            waitUntil { loginRequests.isNotEmpty() }
            assertEquals(1, permission.prompts)
            assertEquals(listOf("/index.php/login/v2"), loginRequests)
        }

    @Test
    fun refusedPermissionDoesNotStartTheLogin() =
        runComposeUiTest {
            val permission = FakePermission("nas.local", grant = false)
            showOnboarding(permission)
            submit("nas.local")
            onAllNodesWithText("Continue")[1].performClick()
            waitForIdle()
            onNodeWithText("cannot reach a server on your local network", substring = true).assertIsDisplayed()
            assertEquals(1, permission.prompts)
            assertEquals(emptyList(), loginRequests)
        }

    @Test
    fun publicServerSkipsTheDialog() =
        runComposeUiTest {
            val permission = FakePermission("nas.local", grant = true)
            showOnboarding(permission)
            submit("cloud.example.org")
            waitUntil { loginRequests.isNotEmpty() }
            onAllNodesWithText("Access to your local network").fetchSemanticsNodes().let { assertEquals(0, it.size) }
            assertEquals(0, permission.prompts)
        }
}
