package io.github.tfar.tohoop.feature.onboarding

import io.github.tfar.tohoop.core.data.JoinAs
import io.github.tfar.tohoop.core.data.PersonLookup
import io.github.tfar.tohoop.core.data.RepositoryConnector
import io.github.tfar.tohoop.core.data.RepositorySetup
import io.github.tfar.tohoop.core.model.PersonLabel
import io.github.tfar.tohoop.core.model.UserId
import io.github.tfar.tohoop.core.webdav.NextcloudAccount
import io.github.tfar.tohoop.core.webdav.NextcloudLogin
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

// Dispatchers.setMain is the documented way to test viewModelScope; it is still marked experimental.
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val opened = mutableListOf<String>()
    private val connected = mutableListOf<Pair<String, JoinAs>>()
    private var lookup: PersonLookup = PersonLookup.NotFound
    private var usedAvatars: Set<String> = emptySet()

    private val connector =
        object : RepositoryConnector {
            override suspend fun connect(
                account: NextcloudAccount,
                path: String,
                joinAs: JoinAs,
            ) {
                connected += path to joinAs
            }

            override suspend fun findPerson(
                account: NextcloudAccount,
                path: String,
                code: String,
                expectedUser: UserId?,
            ): PersonLookup = lookup

            override suspend fun usedAvatars(
                account: NextcloudAccount,
                path: String,
            ): Set<String> = usedAvatars
        }
    private val requests = mutableListOf<HttpRequestData>()
    private var loginFinished = false
    private var markerExists = false

    private val json = headersOf(HttpHeaders.ContentType, "application/json")
    private val xml = headersOf(HttpHeaders.ContentType, "application/xml")

    // The engine runs on the test dispatcher, so virtual time controls the HTTP calls too.
    private val http =
        HttpClient(
            MockEngine(
                MockEngineConfig().apply {
                    dispatcher = this@OnboardingViewModelTest.dispatcher
                    addHandler { request ->
                        requests += request
                        val path = request.url.encodedPath
                        when {
                            path == "/index.php/login/v2" -> {
                                respond(START, HttpStatusCode.OK, json)
                            }

                            path == "/login/v2/poll" && !loginFinished -> {
                                respond("", HttpStatusCode.NotFound)
                            }

                            path == "/login/v2/poll" -> {
                                respond(POLL_OK, HttpStatusCode.OK, json)
                            }

                            request.method.value == "PROPFIND" -> {
                                respond(FOLDERS, HttpStatusCode.MultiStatus, xml)
                            }

                            path.endsWith("/tohoop.json") && request.method.value == "GET" -> {
                                if (markerExists) {
                                    respond("""{"formatVersion":"1.0","repoId":"r"}""", HttpStatusCode.OK, json)
                                } else {
                                    respond("", HttpStatusCode.NotFound)
                                }
                            }

                            else -> {
                                respond("", HttpStatusCode.Created)
                            }
                        }
                    }
                },
            ),
        )

    private fun viewModel() =
        OnboardingViewModel(
            NextcloudLogin(http),
            RepositorySetup(http),
            connector,
            UrlOpener { opened += it },
        )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Submits the server address. The login page opens; the login is not finished yet. */
    private fun TestScope.submitServer(viewModel: OnboardingViewModel) {
        viewModel.server.onInputChange("cloud.example.org")
        viewModel.server.onSubmit()
        runCurrent()
    }

    /** Lets the user finish the login in the browser; the next poll succeeds. */
    private fun TestScope.finishLogin() {
        loginFinished = true
        advanceTimeBy(POLL_STEP)
        runCurrent()
    }

    @Test
    fun plainHttpIsRefused() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.server.onInputChange("http://192.168.1.10")
            viewModel.server.onSubmit()
            assertEquals(
                OnboardingError.SERVER_NOT_HTTPS,
                (viewModel.state.value as OnboardingUiState.EnterServer).error,
            )
            assertEquals(emptyList(), requests)
        }

    @Test
    fun createsANewRepositoryAndConnects() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            submitServer(viewModel)
            assertIs<OnboardingUiState.WaitingForLogin>(viewModel.state.value)
            assertEquals(listOf("https://cloud.example.org/login/v2/flow/abc"), opened)
            advanceTimeBy(POLL_STEP * 3) // still waiting
            assertIs<OnboardingUiState.WaitingForLogin>(viewModel.state.value)

            finishLogin()
            val folders = viewModel.state.value as OnboardingUiState.PickFolder
            assertEquals(listOf("Familie"), folders.folders)

            viewModel.folder.onOpen("Familie")
            advanceUntilIdle()
            viewModel.folder.onUse()
            advanceUntilIdle()
            assertEquals(true, (viewModel.state.value as OnboardingUiState.EnterProfile).createsRepository)

            viewModel.profile.onNicknameChange("  Anna ")
            viewModel.profile.onFinish()
            assertEquals(
                OnboardingError.AVATAR_MISSING,
                (viewModel.state.value as OnboardingUiState.EnterProfile).error,
                "the avatar is required, the nickname is not enough",
            )
            viewModel.profile.onEmoji("🌻")
            viewModel.profile.onFinish()
            advanceUntilIdle()
            assertEquals(listOf<Pair<String, JoinAs>>("Familie" to JoinAs.NewPerson("🌻", "Anna")), connected)
            val marker = requests.single { it.method.value == "PUT" }
            assertEquals("/remote.php/dav/files/anna/Familie/tohoop.json", marker.url.encodedPath)
        }

    @Test
    fun joinsAnExistingRepositoryWithoutWritingAMarker() =
        runTest(dispatcher) {
            markerExists = true
            val viewModel = viewModel()
            submitServer(viewModel)
            finishLogin()
            viewModel.folder.onUse()
            advanceUntilIdle()
            assertIs<OnboardingUiState.ChoosePerson>(viewModel.state.value)
            viewModel.join.onNewPerson()
            assertEquals(false, (viewModel.state.value as OnboardingUiState.EnterProfile).createsRepository)
            // Without a nickname: the avatar alone is enough.
            viewModel.profile.onEmoji("🦊")
            viewModel.profile.onFinish()
            advanceUntilIdle()
            assertEquals(listOf<Pair<String, JoinAs>>("" to JoinAs.NewPerson("🦊", null)), connected)
            assertEquals(0, requests.count { it.method.value == "PUT" })
        }

    @Test
    fun avatarsOfOtherPeopleCannotBeChosen() =
        runTest(dispatcher) {
            markerExists = true
            usedAvatars = setOf("🌻")
            val viewModel = viewModel()
            submitServer(viewModel)
            finishLogin()
            viewModel.folder.onUse()
            advanceUntilIdle()
            viewModel.join.onNewPerson()
            viewModel.profile.onEmoji("🌻")
            advanceUntilIdle()
            val profile = viewModel.state.value as OnboardingUiState.EnterProfile
            assertEquals(setOf("🌻"), profile.taken)
            assertEquals(null, profile.emoji, "a taken avatar is not selected")
            viewModel.profile.onEmoji("🦊")
            assertEquals("🦊", (viewModel.state.value as OnboardingUiState.EnterProfile).emoji)
        }

    @Test
    fun hostToCheckIsTheParsedHostOfAValidAddress() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.server.onInputChange("https://192.168.1.10:8443/nextcloud")
            assertEquals("192.168.1.10", viewModel.server.hostToCheck())
            viewModel.server.onInputChange("http://192.168.1.10")
            assertEquals(null, viewModel.server.hostToCheck())
        }

    @Test
    fun refusedLocalNetworkShowsAnErrorWithoutRequests() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            viewModel.server.onInputChange("nas.local")
            viewModel.server.onLocalNetworkDenied()
            assertEquals(
                OnboardingUiState.EnterServer("nas.local", OnboardingError.LOCAL_NETWORK_DENIED),
                viewModel.state.value,
            )
            assertEquals(emptyList(), requests)
            // Typing again clears the error.
            viewModel.server.onInputChange("nas.local.")
            assertEquals(null, (viewModel.state.value as OnboardingUiState.EnterServer).error)
        }

    @Test
    fun cancelReturnsToTheServerStep() =
        runTest(dispatcher) {
            val viewModel = viewModel()
            submitServer(viewModel)
            viewModel.server.onCancelLogin()
            advanceUntilIdle()
            assertEquals(OnboardingUiState.EnterServer(), viewModel.state.value)
        }

    @Test
    fun joinsAnExistingPersonWithACode() =
        runTest(dispatcher) {
            markerExists = true
            val viewModel = viewModel()
            submitServer(viewModel)
            finishLogin()
            viewModel.folder.onUse()
            advanceUntilIdle()
            viewModel.join.onExistingPerson()
            viewModel.join.onCodeChange("k7p")
            viewModel.join.onFind()
            assertEquals(OnboardingError.CODE_INVALID, (viewModel.state.value as OnboardingUiState.JoinPerson).error)

            lookup = PersonLookup.Found(PersonLabel(UserId("usr-anna"), "Anna", "🌻", null))
            viewModel.join.onCodeChange("k7p 2qx")
            viewModel.join.onFind()
            advanceUntilIdle()
            assertEquals("Anna", (viewModel.state.value as OnboardingUiState.JoinPerson).found?.person?.nickname)
            viewModel.join.onConfirm()
            advanceUntilIdle()
            assertEquals(listOf<Pair<String, JoinAs>>("" to JoinAs.ExistingPerson(UserId("usr-anna"))), connected)
        }

    @Test
    fun scannedCodeOfAnotherFolderIsRefused() =
        runTest(dispatcher) {
            markerExists = true
            val viewModel = viewModel()
            submitServer(viewModel)
            finishLogin()
            viewModel.folder.onUse()
            advanceUntilIdle()
            viewModel.join.onExistingPerson()
            viewModel.join.onStartScan()
            viewModel.join.onScanned("tohoop://link?v=1&repo=other&user=usr-anna&code=K7P2QX")
            val state = viewModel.state.value as OnboardingUiState.JoinPerson
            assertEquals(OnboardingError.CODE_OTHER_FOLDER, state.error)
            assertEquals(false, state.scanning)
            viewModel.join.onScanned("not a link")
            assertEquals(OnboardingError.CODE_INVALID, (viewModel.state.value as OnboardingUiState.JoinPerson).error)
        }

    private companion object {
        const val COLLECTION = "<d:resourcetype><d:collection/></d:resourcetype>"
        val POLL_STEP = 2.seconds
        const val START =
            """{"poll":{"token":"t","endpoint":"https://cloud.example.org/login/v2/poll"},""" +
                """"login":"https://cloud.example.org/login/v2/flow/abc"}"""
        const val POLL_OK = """{"server":"https://cloud.example.org","loginName":"anna","appPassword":"pw"}"""
        const val FOLDERS =
            """<d:multistatus xmlns:d="DAV:">""" +
                """<d:response><d:href>/remote.php/dav/files/anna/</d:href>""" +
                "<d:propstat><d:prop>$COLLECTION</d:prop></d:propstat></d:response>" +
                """<d:response><d:href>/remote.php/dav/files/anna/Familie/</d:href>""" +
                "<d:propstat><d:prop>$COLLECTION</d:prop></d:propstat></d:response>" +
                """</d:multistatus>"""
    }
}
