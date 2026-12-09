package io.github.eyalshimshi.betterstips.util

import io.github.eyalshimshi.betterstips.data.ChatDraft
import io.github.eyalshimshi.betterstips.data.ChatDrafts
import io.github.eyalshimshi.betterstips.data.model.Answer
import io.github.eyalshimshi.betterstips.data.model.Author
import io.github.eyalshimshi.betterstips.ui.question.AnswerReplies
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v0.27 (D-195 to D-197): replying while editing an answer (#56), drafts in chats (#57), and carets in quotes as text. */
class RulesV27Test {
    private fun source(path: String): File = listOf(File("src/main/$path"), File("app/src/main/$path")).first { it.exists() }

    private fun person(id: Long) = Author("p$id", id, null, anonymous = false, online = false)

    // --- Replying while editing an answer (#56) ---

    private fun answer(id: Long, text: String = "x") = Answer(id, 1L, text, null, 0, 0, false, person(id), emptyList())

    @Test
    fun replyWhileEditing_countsFromTheEditedAnswer() {
        val answers = listOf(answer(10), answer(11), answer(12), answer(13), answer(14))
        assertEquals("a new answer, from the bottom", 5, AnswerReplies.count(answers, 10L))
        assertEquals("editing the fourth, to the first", 3, AnswerReplies.count(answers, 10L, editingId = 13L))
        assertEquals("to the one right above", 1, AnswerReplies.count(answers, 12L, editingId = 13L))
        assertNull("not to itself", AnswerReplies.count(answers, 13L, editingId = 13L))
        assertNull("not down", AnswerReplies.count(answers, 14L, editingId = 13L))
        assertNull("the edited answer is gone", AnswerReplies.count(answers, 10L, editingId = 99L))
        assertNull("the target is gone", AnswerReplies.count(answers, 99L))
    }

    @Test
    fun replyWhileEditing_startsFromTheAnswersOwnPointer() {
        val answers = listOf(answer(10), answer(11), answer(12, "^^\nכן"), answer(13, "שלום"), answer(14, "9^ רחוק"))
        assertEquals(10L, AnswerReplies.repliedTo(answers, answers[2])?.id)
        assertNull("no pointer", AnswerReplies.repliedTo(answers, answers[3]))
        assertNull("above the first answer", AnswerReplies.repliedTo(answers, answers[4]))
        val count = AnswerReplies.count(answers, 11L, editingId = 12L)
        assertEquals("a swipe while editing replaces its pointer", "^\nכן", ReplyRefs.withReply(answers[2].text, count ?: 0))
    }

    // --- Drafts in chats (#57) ---

    @Test
    fun chatDrafts_keptPerChatTheLatestLast() {
        val a = ChatDrafts.Key(1L, 5L)
        val b = ChatDrafts.Key(1L, 6L)
        val otherAccount = ChatDrafts.Key(2L, 5L)
        var drafts = ChatDrafts.putDraft(emptyMap(), a, ChatDraft("שלום"))
        drafts = ChatDrafts.putDraft(drafts, b, ChatDraft("^^\nמה", replyTo = 77L))
        drafts = ChatDrafts.putDraft(drafts, otherAccount, ChatDraft("another account", about = 123L))
        drafts = ChatDrafts.putDraft(drafts, a, ChatDraft("שלום לך"))
        assertEquals("the latest last", listOf(b, otherAccount, a), drafts.keys.toList())
        assertEquals("no words, no draft", listOf(otherAccount, a), ChatDrafts.putDraft(drafts, b, ChatDraft("  ")).keys.toList())
        assertSame("nothing new", drafts, ChatDrafts.putDraft(drafts, a, ChatDraft("שלום לך")))
        val read = ChatDrafts.decode(ChatDrafts.encode(drafts))
        assertEquals("read back as written", drafts, read)
        assertEquals(listOf(b, otherAccount, a), read.keys.toList())
        val many = (1L..ChatDrafts.MAX + 5L).fold(emptyMap<ChatDrafts.Key, ChatDraft>()) { kept, id ->
            ChatDrafts.putDraft(kept, ChatDrafts.Key(1L, id), ChatDraft("x$id"))
        }
        assertEquals(ChatDrafts.MAX, many.size)
        assertFalse("the one written in longest ago goes", ChatDrafts.Key(1L, 1L) in many)
    }

    @Test
    fun chatDrafts_previewInChats() {
        assertEquals("its words, on one line", "מה קורה", ChatDrafts.preview(ChatDraft("^^\nמה   קורה")))
        assertNull("a reply with nothing typed yet", ChatDrafts.preview(ChatDraft("^^\n")))
        assertNull(ChatDrafts.preview(null))
        assertEquals("a link stays", "https://stips.co.il/ask/1", ChatDrafts.preview(ChatDraft("https://stips.co.il/ask/1")))
    }

    @Test
    fun chatDrafts_stayOnThePhone() {
        val store = source("java/io/github/eyalshimshi/betterstips/data/ChatDrafts.kt").readText()
        assertTrue("never in backups", store.contains("File(context.noBackupFilesDir, FILE_NAME)"))
        val app = source("java/io/github/eyalshimshi/betterstips/StipsApp.kt").readText()
        assertTrue("signing out forgets them", app.contains("chatDrafts.clear()"))
    }

    // --- Carets in quotes are written about, not replies (the owner's ask) ---

    @Test
    fun replyRefs_quotedCaretsAreText() {
        assertTrue("straight quotes", ReplyRefs.parse("מה זה \"^\" בסטיפס?").refs.isEmpty())
        assertTrue("curly and Hebrew quotes, numbers too", ReplyRefs.parse("\u201C^^\u201D ו\u05F44^\u05F4 ו\"^3\"").refs.isEmpty())
        assertEquals("a quote on one side only is still a pointer", listOf(2), ReplyRefs.parse("\"^^ צודק").refs.map { it.count })
        val text = "^^\nכתבו \"^\" כדי להגיב"
        assertEquals("only the real pointer", listOf(2), ReplyRefs.parse(text).refs.map { it.count })
        val resolved = ReplyRefs.resolve(text, 5)
        assertEquals(listOf(3), resolved.targets)
        assertEquals(1, resolved.inBody.size)
        assertEquals("a reply goes above it", "^^\n\"^\" x", ReplyRefs.withReply("\"^\" x", 2))
    }
}
