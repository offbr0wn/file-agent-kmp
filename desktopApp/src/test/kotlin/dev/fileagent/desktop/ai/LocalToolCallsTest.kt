package dev.fileagent.desktop.ai

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalToolCallsTest {
    private val q = "<|\"|>"

    /** The error a tester saw on 2026-12-05: Gemma sent `path:""` and LiteRT-LM gave up. */
    private val seen = "Failed to call nativeSendMessage: INVALID_ARGUMENT: Failed to parse tool calls from code block: " +
        "call:list_dir{path:$q$q$q$q}\nfull response: <|tool_call>call:list_dir{path:$q$q$q$q}<tool_call|>\n" +
        "error: Failed to parse FC tool calls: FallThrough(ParseCancelledError(InputMismatchError { text: \"<|\\\"|><|\\\"|>\" }))"

    @Test
    fun readsTheCallTheLibraryRejected() {
        val r = LocalToolCalls.recover(seen)!!
        assertEquals(listOf("list_dir"), r.calls.map { it.first })
        assertEquals(JsonPrimitive(""), r.calls[0].second["path"])
        assertEquals("", r.text)
    }

    @Test
    fun spotsParseErrorsEvenWhenWrapped() {
        val e = RuntimeException("outer", IllegalArgumentException(seen))
        assertTrue(LocalToolCalls.isParseError(e))
        assertEquals("list_dir", LocalToolCalls.recover(e)!!.calls.single().first)
        assertFalse(LocalToolCalls.isParseError(IllegalStateException("out of memory")))
    }

    @Test
    fun readsSeveralCallsWithMixedValues() {
        val msg = "Failed to parse tool calls\nfull response: Sorting now.<|tool_call>call:propose_move{from:${q}Download/a.pdf$q," +
            "to:${q}Docs/a.pdf$q}<tool_call|><|tool_call>call:show_files{paths:[${q}a$q,${q}b$q],limit:5,all:true}<tool_call|>\nerror: x"
        val r = LocalToolCalls.recover(msg)!!
        assertEquals(listOf("propose_move", "show_files"), r.calls.map { it.first })
        assertEquals(JsonPrimitive("Docs/a.pdf"), r.calls[0].second["to"])
        assertEquals(JsonArray(listOf(JsonPrimitive("a"), JsonPrimitive("b"))), r.calls[1].second["paths"])
        assertEquals(JsonPrimitive(5), r.calls[1].second["limit"])
        assertEquals(JsonPrimitive(true), r.calls[1].second["all"])
        assertEquals("Sorting now.", r.text)
    }

    /**
     * The error from 2026-12-07 ("tidy up my downloads"): Gemma opened the path string and never
     * closed it, so LiteRT-LM gave up and the chat stopped.
     */
    @Test
    fun readsAStringTheModelNeverClosed() {
        val msg = "Failed to call nativeSendMessage: INVALID_ARGUMENT: Failed to parse tool calls from code block: " +
            "call:list_dir{path:${q}Download}\nfull response: <|tool_call>call:list_dir{path:${q}Download}<tool_call|>\n" +
            "error: Failed to parse FC tool calls: FallThrough(ParseCancelledError(NoAltError(NoViableAltError { }))))"
        val r = LocalToolCalls.recover(msg)!!
        assertEquals(listOf("list_dir"), r.calls.map { it.first })
        assertEquals(JsonPrimitive("Download"), r.calls[0].second["path"])
        assertEquals("", r.text)
    }

    @Test
    fun anUnclosedEmptyStringIsEmpty() {
        val msg = "Failed to parse tool calls\nfull response: <|tool_call>call:list_dir{path:$q}<tool_call|>\nerror: x"
        assertEquals(JsonPrimitive(""), LocalToolCalls.recover(msg)!!.calls.single().second["path"])
    }

    @Test
    fun anUnclosedStringDoesNotSwallowTheNextCall() {
        val msg = "Failed to parse tool calls\nfull response: <|tool_call>call:list_dir{path:${q}Download}<tool_call|>" +
            "<|tool_call>call:file_info{path:${q}Download/a.pdf$q}<tool_call|>\nerror: x"
        val r = LocalToolCalls.recover(msg)!!
        assertEquals(listOf("list_dir", "file_info"), r.calls.map { it.first })
        assertEquals(JsonPrimitive("Download"), r.calls[0].second["path"])
        assertEquals(JsonPrimitive("Download/a.pdf"), r.calls[1].second["path"])
    }

    @Test
    fun givesUpWhenThereIsNoCall() {
        assertNull(LocalToolCalls.recover("Failed to parse tool calls from code block: garbage"))
        assertNull(LocalToolCalls.recover("call:list_dir{path:${q}never closed"))
    }

    @Test
    fun friendlyErrorHidesTheLibraryText() {
        val e = LocalAiException(RuntimeException(seen))
        assertFalse(e.message!!.contains("nativeSendMessage"))
        assertTrue(e.cause!!.message!!.contains("nativeSendMessage"))
    }

    @Test
    fun gemmaMarkersAreTakenOutOfReplies() {
        assertEquals("Download has 2 old installers.", LocalToolCalls.cleanText("Download has 2 old installers.<end_of_turn>"))
        assertEquals("", LocalToolCalls.cleanText("<|tool_response> <eos>"))
        assertEquals("Keep a < b > c", LocalToolCalls.cleanText("Keep a < b > c"))
    }

    /** Gemma closed a list with `}` instead of `]`. Reading it used to loop for ever and run out of memory. */
    @Test(timeout = 5_000)
    fun listClosedWithTheWrongBracketStillReads() {
        val msg = "Failed to parse tool calls\nfull response: " +
            "<|tool_call>call:show_files{paths:[${q}a.jpg$q,${q}b.jpg$q}<tool_call|>\nerror: x"
        val r = LocalToolCalls.recover(msg)!!
        assertEquals("show_files", r.calls.single().first)
        assertEquals(JsonArray(listOf(JsonPrimitive("a.jpg"), JsonPrimitive("b.jpg"))), r.calls[0].second["paths"])
    }

    @Test(timeout = 5_000)
    fun listClosedWithTheWrongBracketBeforeMoreArgsKeepsTheList() {
        val msg = "Failed to parse tool calls\nfull response: <|tool_call>call:show_files{paths:[${q}a$q},limit:5}<tool_call|>\nerror: x"
        val r = LocalToolCalls.recover(msg)!!
        assertEquals("show_files", r.calls.single().first)
        assertEquals(JsonArray(listOf(JsonPrimitive("a"))), r.calls[0].second["paths"])
    }
}
