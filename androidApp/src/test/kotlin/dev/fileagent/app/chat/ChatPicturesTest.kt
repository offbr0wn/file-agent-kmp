package dev.fileagent.app.chat

import android.app.Application
import android.net.Uri
import dev.fileagent.app.data.PlacesRepository
import dev.fileagent.app.Provider
import dev.fileagent.app.account.AccountRepository
import dev.fileagent.app.ai.AiRepository
import dev.fileagent.app.data.FakeIncomingFiles
import dev.fileagent.app.data.FileWorkRunner
import dev.fileagent.app.data.UndoHistory
import dev.fileagent.app.review.GoodTidies
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Pictures in the message box, which need real addresses. The fake never manages to save one, as on a full phone. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChatPicturesTest {
    private val dispatcher = StandardTestDispatcher()
    private val session = ChatViewModelTest.FakeSession()
    private val picture = Uri.parse("content://photos/1")

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private fun send(text: String): ChatViewModel {
        val work = object : FileWorkRunner {
            override fun run(label: String, onFailure: () -> Unit, block: suspend () -> String) = Unit
        }
        val vm = ChatViewModel(
            session,
            ChatViewModelTest.FakeFiles(),
            ChatViewModelTest.FakeMemory(),
            PlacesRepository({ emptyList() }, {}),
            UndoHistory({ emptyList() }, {}),
            work,
            AccountRepository(ChatViewModelTest.FakeApi(5)),
            AiRepository(ChatViewModelTest.FakeAi(Provider.Claude)),
            FakeIncomingFiles(),
            PlainChatText,
            GoodTidies(),
            dispatcher,
        )
        vm.onIntent(ChatIntent.Send(text, listOf(picture)))
        dispatcher.scheduler.advanceUntilIdle()
        return vm
    }

    @Test
    fun picturesThatCouldNotBeSavedGoBackInTheBox() {
        val vm = send("")
        assertEquals(emptyList<String>(), session.sent)
        assertEquals(UnsentMessage("", listOf(picture)), vm.state.value.unsent)
    }

    @Test
    fun theWordsStillGo() {
        val vm = send("what is this?")
        assertEquals(listOf("what is this?"), session.sent)
        assertNull(vm.state.value.unsent)
    }
}
