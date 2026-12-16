package io.github.eyalshimshi.betterstips.util

import io.github.eyalshimshi.betterstips.SpecialAccounts
import io.github.eyalshimshi.betterstips.data.AnswerDraft
import io.github.eyalshimshi.betterstips.data.AnswerDrafts
import io.github.eyalshimshi.betterstips.data.AppSettings
import io.github.eyalshimshi.betterstips.data.ChatDraft
import io.github.eyalshimshi.betterstips.data.ChatDrafts
import io.github.eyalshimshi.betterstips.data.ChatUnreadMarks
import io.github.eyalshimshi.betterstips.data.QuestionSwipe
import io.github.eyalshimshi.betterstips.data.ReplyTargets
import io.github.eyalshimshi.betterstips.data.api.StipsApi
import io.github.eyalshimshi.betterstips.data.model.Answer
import io.github.eyalshimshi.betterstips.data.model.AnswerLink
import io.github.eyalshimshi.betterstips.data.model.Author
import io.github.eyalshimshi.betterstips.data.model.ChatMessage
import io.github.eyalshimshi.betterstips.data.model.Question
import io.github.eyalshimshi.betterstips.data.parse.Parsers
import io.github.eyalshimshi.betterstips.ui.question.AnswerReplies
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.ZoneId
import io.github.eyalshimshi.betterstips.data.BioMarkSync
import io.github.eyalshimshi.betterstips.data.UserBadges
import io.github.eyalshimshi.betterstips.ui.components.ExpertJson

/**
 * v0.27: replying while editing an answer (#56), drafts in chats (#57) and carets in quotes as text (D-195 to D-197);
 * then the profile photo, a question's edit history, answer drafts, two easy replies, notification actions, chats
 * marked unread, exporting a chat, and YouTube, Spotify and Pinterest links (D-199 to D-206), with cards for links in
 * a text (D-207); then Fallen's advice: expert mode for the developer only, and chat names only from the app's own
 * taps (D-208, D-209).
 */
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

    // --- The profile photo (D-199): Stips' upload script fails on a part's Content-Length ---

    @Test
    fun photoUpload_writtenAsBrowsersWriteIt() {
        val bytes = byteArrayOf(1, 2, 3)
        val head = "------StipsPlusab\r\n" +
            "Content-Disposition: form-data; name=\"file\"; filename=\"photo.jpg\"\r\n" +
            "Content-Type: image/jpeg\r\n\r\n"
        val tail = "\r\n------StipsPlusab--\r\n"
        val body = StipsApi.multipartBody("----StipsPlusab", "file", "photo.jpg", "image/jpeg", bytes)
        assertArrayEquals(head.toByteArray() + bytes + tail.toByteArray(), body)
        val api = source("java/io/github/eyalshimshi/betterstips/data/api/StipsApi.kt").readText()
        assertFalse("OkHttp's multipart writes the part's Content-Length (HTTP 500)", api.contains("import okhttp3.MultipartBody"))
    }

    // --- A question's edit history (D-200) ---

    private val questionRevisions = Parsers.questionRevisions(
        Parsers.envelope(
            """{"status":"ok","data":[""" +
                """{"objType":"omniobj_revision","data":{"id":3,"editor":"moderator","jsonstring":"{\"q\":\"Second title\",\"text_content\":\"words &amp; more\",\"tagslist\":[\"a\",\"b\"],\"q_link\":\"\"}"},"extra":{"hebrew_time":"לפני שעה"}},""" +
                """{"objType":"omniobj_revision","data":{"id":2,"editor":"owner","jsonstring":"{\"q\":\"First title\",\"q_link\":\"https://a.example\"}"}},""" +
                """{"objType":"omniobj_revision","data":{"id":1,"jsonstring":"not json"}}""" +
                """]}""",
        ),
    )

    @Test
    fun questionHistory_readFromStips() {
        assertEquals(3, questionRevisions.size)
        val newest = questionRevisions[0]
        assertEquals("Second title", newest.title)
        assertEquals("decoded once", "words & more", newest.body)
        assertEquals(listOf("a", "b"), newest.topics)
        assertEquals("no link then", "", newest.link)
        assertEquals("moderator", newest.editor)
        assertEquals("לפני שעה", newest.timeText)
        assertNull("the edit didn't keep the words", questionRevisions[1].body)
        assertEquals("https://a.example", questionRevisions[1].link)
        assertNull("unreadable: nothing known", questionRevisions[2].title)
        assertNull(questionRevisions[2].link)
        fun item(flag: String) = Parsers.question(Json.parseToJsonElement("""{"objType":"ask","data":{"id":5,"q":"t"$flag}}"""))
        assertTrue("edited", item(""","revision_flg":1""")!!.edited)
        assertFalse(item(""","revision_flg":0""")!!.edited)
        assertFalse(item("")!!.edited)
    }

    @Test
    fun questionHistory_versionsNewestFirst() {
        val current = Question(
            id = 5, title = "Third title", body = "now", topics = listOf("c"), postedAt = null, answerCount = 0, pinCount = 0,
            channelId = 0, author = person(1), cover = null, link = null, edited = true,
        )
        val versions = EditHistory.questionVersions(current, questionRevisions)
        assertEquals(listOf("Third title", "Second title", "First title", "First title"), versions.map { it.title })
        assertEquals("the newest edit made the current version", EditHistory.Editor.Moderator, versions[0].editedBy)
        assertTrue(versions[0].current)
        assertEquals(listOf("words & more", "words & more"), versions.drop(1).take(2).map { it.body })
        assertEquals(listOf(null, null, "https://a.example", "https://a.example"), versions.map { it.link })
        assertEquals(EditHistory.Editor.Owner, versions[1].editedBy)
        assertTrue("the oldest is the original", versions.last().original)
        assertFalse(SwipeRules.questionAvailable(QuestionSwipe.History, isOwner = false, authorId = 2L, anonymous = false, me = 1L, edited = false))
        assertTrue(SwipeRules.questionAvailable(QuestionSwipe.History, isOwner = true, authorId = 1L, anonymous = false, me = 1L, edited = true))
    }

    // --- Two easy replies (D-202): a held swipe adds the second ---

    @Test
    fun twoReplies_stackedPointers() {
        assertEquals(listOf(2, 1), ReplyRefs.leadingCounts("^^\n^\nשניכם צודקים"))
        assertEquals("a held swipe adds one", "^^\n^\nשניכם", ReplyRefs.withReplies("^^\nשניכם", listOf(2, 1), replaced = 1))
        assertEquals("a quick swipe replaces both", "^^^\nטקסט", ReplyRefs.withReplies("^^\n^\nטקסט", listOf(3), replaced = 2))
        assertEquals("one for one stays in place", "^^ טקסט", ReplyRefs.withReplies("^ טקסט", listOf(2)))
        assertEquals("none takes them out", "טקסט", ReplyRefs.withReplies("^^\n^\nטקסט", emptyList(), replaced = 2))
        assertEquals("^^\n^\nשלום", ReplyRefs.withReplies("שלום", listOf(2, 1), replaced = 0))

        val answers = listOf(answer(10), answer(11), answer(12, "^^\n^\nשניכם"), answer(13))
        assertEquals(listOf(10L, 11L), AnswerReplies.repliedToAll(answers, answers[2]).map { it.id })
        assertEquals("the first, as before", 10L, AnswerReplies.repliedTo(answers, answers[2])?.id)
        val one = listOf(answers[0])
        assertTrue(AnswerReplies.canAdd(one, answers, 11L))
        assertFalse("not the same one twice", AnswerReplies.canAdd(one, answers, 10L))
        assertFalse("not without a first", AnswerReplies.canAdd(emptyList(), answers, 11L))
        assertFalse("two at most", AnswerReplies.canAdd(answers.take(2), answers, 12L))
        assertFalse("only up from the edited answer", AnswerReplies.canAdd(one, answers, 13L, editingId = 12L))

        assertEquals(listOf(5L), ReplyTargets.decode(5L))
        assertEquals(listOf(5L, 6L), ReplyTargets.decode("5,6"))
        assertEquals(listOf(7L), ReplyTargets.decode("x,7,0"))
        assertEquals(emptyList<Long>(), ReplyTargets.decode(null))
    }

    @Test
    fun twoReplies_deletingOnesCaretsEndsThatOne() {
        val both = listOf(10L, 11L)
        assertEquals("the first one's line deleted", listOf(11L), AnswerReplies.keptAfterEdit(both, listOf(4, 3), listOf(3)))
        assertEquals("the second one's", listOf(10L), AnswerReplies.keptAfterEdit(both, listOf(4, 3), listOf(4)))
        assertEquals("both", emptyList<Long>(), AnswerReplies.keptAfterEdit(both, listOf(4, 3), emptyList()))
        assertEquals("only the words changed", both, AnswerReplies.keptAfterEdit(both, listOf(4, 3), listOf(4, 3)))
        assertEquals("a pointer typed over: the first stays, as with one reply", listOf(10L), AnswerReplies.keptAfterEdit(both, listOf(4, 3), listOf(7)))
        assertEquals("a written pointer below them deleted", both, AnswerReplies.keptAfterEdit(both, listOf(4, 3, 9), listOf(4, 3)))
        assertEquals("the first one's line, a written pointer below", listOf(11L), AnswerReplies.keptAfterEdit(both, listOf(4, 3, 9), listOf(3, 9)))
        assertEquals("one reply, its count changed by hand", listOf(10L), AnswerReplies.keptAfterEdit(listOf(10L), listOf(4), listOf(5)))
        assertEquals(emptyList<Long>(), AnswerReplies.keptAfterEdit(listOf(10L), listOf(4), emptyList()))
    }

    // --- Answer drafts (D-201) and chats marked unread (D-204) ---

    @Test
    fun answerDrafts_keptPerQuestion() {
        val a = AnswerDrafts.Key(1L, 100L)
        val b = AnswerDrafts.Key(1L, 101L)
        var drafts = AnswerDrafts.putDraft(emptyMap(), a, AnswerDraft("שלום", replyTo = listOf(5L, 6L)))
        drafts = AnswerDrafts.putDraft(drafts, b, AnswerDraft("", link = AnswerLink("https://a.example", "A"), anonymous = true))
        assertEquals("a link alone is worth keeping", listOf(a, b), drafts.keys.toList())
        assertEquals("no words and no link: gone", listOf(b), AnswerDrafts.putDraft(drafts, a, AnswerDraft("  ", anonymous = true)).keys.toList())
        assertSame("nothing new", drafts, AnswerDrafts.putDraft(drafts, a, AnswerDraft("שלום", replyTo = listOf(5L, 6L))))
        val read = AnswerDrafts.decode(AnswerDrafts.encode(drafts))
        assertEquals("read back as written", drafts, read)
        assertEquals(listOf(a, b), read.keys.toList())
        val many = (1L..AnswerDrafts.MAX + 3L).fold(emptyMap<AnswerDrafts.Key, AnswerDraft>()) { kept, id ->
            AnswerDrafts.putDraft(kept, AnswerDrafts.Key(1L, id), AnswerDraft("x$id"))
        }
        assertEquals(AnswerDrafts.MAX, many.size)
        assertFalse("the one written in longest ago goes", AnswerDrafts.Key(1L, 1L) in many)
    }

    @Test
    fun unreadMarks_perAccount() {
        var marks = ChatUnreadMarks.withMark(emptyMap(), 1L, 5L, true)
        marks = ChatUnreadMarks.withMark(marks, 1L, 6L, true)
        marks = ChatUnreadMarks.withMark(marks, 2L, 5L, true)
        assertEquals(setOf(5L, 6L), marks[1L])
        assertSame("already marked", marks, ChatUnreadMarks.withMark(marks, 1L, 5L, true))
        assertSame("not marked", marks, ChatUnreadMarks.withMark(marks, 1L, 9L, false))
        assertEquals("read back as written", marks, ChatUnreadMarks.decode(ChatUnreadMarks.encode(marks)))
        assertEquals("an account's last mark takes it away", setOf(1L), ChatUnreadMarks.withMark(marks, 2L, 5L, false).keys)
        val many = (1L..ChatUnreadMarks.MAX + 2L).fold(emptyMap<Long, Set<Long>>()) { kept, id -> ChatUnreadMarks.withMark(kept, 1L, id, true) }
        assertEquals(ChatUnreadMarks.MAX, many.getValue(1L).size)
        assertFalse("the oldest mark goes", 1L in many.getValue(1L))
        assertEquals("unreadable lines are left out", mapOf(3L to setOf(4L)), ChatUnreadMarks.decode("x:1\n3:4,y\n5:"))
    }

    @Test
    fun answerDraftsAndUnreadMarks_stayOnThePhone() {
        for (store in listOf("AnswerDrafts", "ChatUnreadMarks")) {
            assertTrue(store, source("java/io/github/eyalshimshi/betterstips/data/$store.kt").readText().contains("File(context.noBackupFilesDir, FILE_NAME)"))
        }
        val app = source("java/io/github/eyalshimshi/betterstips/StipsApp.kt").readText()
        assertTrue("signing out forgets them", app.contains("answerDrafts.clear()") && app.contains("chatUnreadMarks.clear()"))
    }

    // --- Reply and Mark as read on a chat's notification (D-203) ---

    @Test
    fun notificationActions_onlyFromTheAppsOwnNotifications() {
        val manifest = source("AndroidManifest.xml").readText()
        assertTrue(Regex("""android:name="\.notify\.ChatActionReceiver"\s+android:exported="false"""").containsMatchIn(manifest))
    }

    // --- Exporting a chat (D-205) ---

    @Test
    fun chatExport_readsAsWhatsAppsDoes() {
        val zone = ZoneId.of("Asia/Jerusalem")
        val at = Instant.parse("2026-12-09T11:14:00Z")
        val messages = listOf(
            ChatMessage(2, "מה נשמע?\r\nהכל טוב  ", at.plusSeconds(60), 7L, 1L),
            ChatMessage(1, "היי", at, 1L, 7L),
            ChatMessage(3, "בלי זמן", null, 7L, 1L),
        )
        assertEquals(
            "9.12.2026, 13:14 - אני: היי\n9.12.2026, 13:15 - דנה: מה נשמע?\nהכל טוב\nדנה: בלי זמן\n",
            ChatExport.text(messages, myId = 1L, myName = "אני", otherName = "דנה", zone = zone),
        )
        assertEquals("Stips+ chat with דנה.txt", ChatExport.fileName("Stips+ chat with דנה"))
        assertEquals("what a file's name can't have", "a b c.txt", ChatExport.fileName("a/b:c?"))
        assertEquals("Stips+ chat.txt", ChatExport.fileName(" / "))
    }

    // --- YouTube and Spotify cards, Pinterest pictures (D-206) ---

    @Test
    fun mediaLinks_youTubeAndSpotify() {
        val watch = MediaLinks.classify("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=42s") as MediaLinks.Media.YouTube
        assertEquals("dQw4w9WgXcQ", watch.id)
        assertEquals("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3DdQw4w9WgXcQ", watch.oembedUrl)
        val forms = listOf(
            "https://youtu.be/dQw4w9WgXcQ?si=abc",
            "https://m.youtube.com/watch?feature=share&v=dQw4w9WgXcQ",
            "https://youtube.com/shorts/dQw4w9WgXcQ",
            "http://music.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com/live/dQw4w9WgXcQ",
        )
        for (link in forms) assertEquals(link, "dQw4w9WgXcQ", (MediaLinks.classify(link) as? MediaLinks.Media.YouTube)?.id)
        assertTrue((MediaLinks.classify("https://youtube.com/shorts/dQw4w9WgXcQ") as MediaLinks.Media.YouTube).short)
        val notVideos = listOf(
            "https://www.youtube.com/@channel",
            "https://www.youtube.com/watch?v=short",
            "https://youtu.be/",
            "https://evil.example/watch?v=dQw4w9WgXcQ",
            "https://www.youtube.com.evil.example/watch?v=dQw4w9WgXcQ",
            "https://user@youtu.be/dQw4w9WgXcQ",
            "https://open.spotify.com/user/4cOdK2wGLETKBW3PvgPWqT",
            "https://open.spotify.com/track/abc",
        )
        for (link in notVideos) assertNull(link, MediaLinks.classify(link))

        val song = MediaLinks.classify("https://open.spotify.com/intl-he/track/4cOdK2wGLETKBW3PvgPWqT?si=x") as MediaLinks.Media.Spotify
        assertEquals(MediaLinks.SpotifyKind.Track, song.kind)
        assertEquals("https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT", song.canonical)
        assertEquals(MediaLinks.SpotifyKind.Playlist, (MediaLinks.classify("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M") as MediaLinks.Media.Spotify).kind)
        assertEquals("the first in a message", watch.id, (MediaLinks.first("שמעת? https://stips.co.il/ask/1 וגם https://youtu.be/dQw4w9WgXcQ") as MediaLinks.Media.YouTube).id)
        assertNull(MediaLinks.first("בלי קישורים"))

        val card = MediaLinks.fromOembed(
            watch,
            """{"title":"Never Gonna Give You Up","author_name":"Rick Astley","thumbnail_url":"https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"}""",
        )
        assertEquals(MediaLinks.Card("Never Gonna Give You Up", "Rick Astley", watch.thumbnailUrl), card)
        assertEquals("a picture from elsewhere isn't taken", watch.thumbnailUrl, MediaLinks.fromOembed(watch, """{"title":"t","thumbnail_url":"https://evil.example/x.jpg"}""")?.thumbnailUrl)
        assertEquals(
            "https://image-cdn-ak.spotifycdn.com/image/ab67",
            MediaLinks.fromOembed(song, """{"title":"Song","thumbnail_url":"https://image-cdn-ak.spotifycdn.com/image/ab67"}""")?.thumbnailUrl,
        )
        assertNull("not over https", MediaLinks.fromOembed(song, """{"title":"t","thumbnail_url":"http://i.scdn.co/image/x"}""")?.thumbnailUrl)
        assertNull("no title, no card", MediaLinks.fromOembed(song, """{"thumbnail_url":"https://i.scdn.co/image/x"}"""))
        assertNull("not JSON", MediaLinks.fromOembed(song, "<html>"))
    }

    @Test
    fun pinterest_picturesOpenInTheViewer() {
        val pin = ImageLinks.classify("https://il.pinterest.com/pin/123456789012345678/") as ImageLinks.Source.PinterestPin
        assertEquals("123456789012345678", pin.id)
        assertEquals("https://www.pinterest.com/oembed.json?url=https%3A%2F%2Fwww.pinterest.com%2Fpin%2F123456789012345678%2F", pin.oembedUrl)
        assertEquals("words before the id", "987654321", (ImageLinks.classify("https://www.pinterest.co.uk/pin/cozy-room--987654321/") as ImageLinks.Source.PinterestPin).id)
        assertEquals("where a short link lands", "555555", (ImageLinks.classify("https://www.pinterest.com/pin/555555/sent/?invite_code=x") as ImageLinks.Source.PinterestPin).id)
        assertEquals("abcD123", (ImageLinks.classify("https://pin.it/abcD123") as ImageLinks.Source.PinterestShort).code)
        assertEquals("https://i.pinimg.com/736x/aa/bb/cc/h.jpg", (ImageLinks.classify("https://i.pinimg.com/736x/aa/bb/cc/h.jpg") as ImageLinks.Source.Direct).imageUrl)
        val notPins = listOf(
            "https://www.pinterest.com/someone/boards/",
            "https://pinterest.evil.example/pin/123456/",
            "https://evilpinterest.com/pin/123456/",
            "https://pin.it/",
            "https://i.pinimg.com/736x/aa/bb/cc/",
        )
        for (link in notPins) assertNull(link, ImageLinks.classify(link))

        val sizes = ImageLinks.fromPinterestOembed("""{"type":"rich","thumbnail_url":"https://i.pinimg.com/236x/aa/bb/cc/h.jpg","thumbnail_width":236}""")
        assertEquals(
            ImageLinks.PinSizes(
                small = "https://i.pinimg.com/236x/aa/bb/cc/h.jpg",
                large = "https://i.pinimg.com/736x/aa/bb/cc/h.jpg",
                original = "https://i.pinimg.com/originals/aa/bb/cc/h.jpg",
            ),
            sizes,
        )
        assertEquals("a PNG original isn't at .jpg", listOf("https://i.pinimg.com/originals/aa/bb/cc/h.jpg", "https://i.pinimg.com/originals/aa/bb/cc/h.png"), sizes?.originals)
        assertNull("only Pinterest's pictures", ImageLinks.fromPinterestOembed("""{"thumbnail_url":"https://evil.example/236x/aa/h.jpg"}"""))
        assertNull(ImageLinks.fromPinterestOembed("""{"thumbnail_url":"http://i.pinimg.com/236x/aa/h.jpg"}"""))
        assertTrue(ImageLinks.isPinterestAddress("https://api.pinterest.com/url_shortener/abc/redirect/"))
        assertFalse("never followed off Pinterest", ImageLinks.isPinterestAddress("https://evil.example/pin/1/"))
        assertFalse(ImageLinks.isPinterestAddress("http://www.pinterest.com/pin/1/"))
    }

    // --- Cards for links in a text, right below their line (D-207) ---

    private fun embedded(text: String, cards: Boolean = true): List<Pair<String, List<String>>> =
        LinkEmbeds.pieces(text, cards).map { piece ->
            text.substring(piece.range) to piece.embeds.map { embed ->
                when (embed) {
                    is LinkEmbeds.Embed.Voice -> "voice " + embed.recording.id
                    is LinkEmbeds.Embed.Card -> "card " + embed.media.canonical
                    is LinkEmbeds.Embed.Gif -> "gif " + embed.gif.src
                }
            }
        }

    @Test
    fun linkEmbeds_aCardRightBelowItsLink() {
        val short = "https://youtube.com/shorts/OjZOgRSITlU?si=e7pZQp4AmtjslgzC"
        val video = "https://www.youtube.com/watch?v=OjZOgRSITlU"
        assertEquals(
            "question 19808148: a Short in the text, which had no card",
            listOf(short to listOf("card $video"), "אני מדברת על הספר לא על הילד" to emptyList<String>()),
            embedded("$short\nאני מדברת על הספר לא על הילד"),
        )
        val song = "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT"
        val voice = "https://voca.ro/1lVEipfjSTbW"
        assertEquals(
            "rows and cards in their links' order, each below its own line",
            listOf("$song $voice" to listOf("card $song", "voice 1lVEipfjSTbW"), "ו-$short" to listOf("card $video")),
            embedded("$song $voice\nו-$short"),
        )
        assertEquals("a video once, whatever its address", listOf(short to listOf("card $video"), video to emptyList<String>()), embedded("$short\n$video"))
        assertEquals("chat bubbles: their card is above the words", listOf("$song $voice" to listOf("voice 1lVEipfjSTbW")), embedded("$song $voice", cards = false))
        val many = (1..4).map { "https://youtu.be/aaaaaaaaaa$it" }
        val pieces = embedded(many.joinToString("\n"))
        assertEquals(MediaLinks.MAX_PER_TEXT, pieces.count { it.second.isNotEmpty() })
        assertEquals("past the most cards, links stay links", many.last() to emptyList<String>(), pieces.last())
        assertEquals("no links: the text as it is", listOf("שלום" to emptyList<String>()), embedded(" שלום\n"))
    }

    // --- Fallen's advice (D-208, D-209) ---

    @Test
    fun expertMode_onlyOnTheDevelopersAccount() {
        val on = AppSettings(expertMode = true)
        assertTrue(on.forAccount(SpecialAccounts.CREATOR_ID).expertMode)
        assertFalse("anyone else, even with it stored as on", on.forAccount(SpecialAccounts.FALLEN_ID).expertMode)
        assertFalse("signed out", on.forAccount(null).expertMode)
        val off = AppSettings()
        assertSame("nothing else changes", off, off.forAccount(SpecialAccounts.FALLEN_ID))
        // Screens read it from the gated settings MainActivity provides, never straight from the store.
        val ui = source("java/io/github/eyalshimshi/betterstips/ui").walkTopDown().filter { it.isFile && it.extension == "kt" }
        for (file in ui) {
            for (line in file.readLines()) {
                if ("expertMode" !in line) continue
                assertTrue("${file.name}: ${line.trim()}", "LocalAppSettings.current.expertMode" in line || "it.expertMode" in line)
            }
        }
    }

    @Test
    fun chatLinks_aNameOnlyFromTheAppsOwnTaps() {
        val link = Shortcuts.chatUri(457393, "מערכת סטיפס")
        assertEquals("another app's link: no name until the profile loads", DeepLink.Conversation(457393, ""), Shortcuts.link(Shortcuts.ACTION_CHAT, link))
        assertEquals("a notification's or the widget's", DeepLink.Conversation(457393, "מערכת סטיפס"), Shortcuts.link(Shortcuts.ACTION_CHAT, link, trusted = true))
    }

    // --- The invisible Stips+ mark in bios (D-211, D-212) ---

    /** The owner's own bio's start, as Stips sent it in December 2026: a Stips++ block (its look) of 30 characters. */
    private val plusPlus = listOf(
        0xfeff, 0x200d, 0x200d, 0x200c, 0x2060, 0x200b, 0x200c, 0x200b, 0x200b, 0x200b, 0x200d, 0x200b, 0x200c, 0x200b, 0x200b,
        0x200d, 0x200b, 0x200b, 0x2060, 0x200b, 0x200c, 0x200b, 0x200b, 0x200d, 0x200d, 0x200c, 0x200d, 0x200d, 0x200c, 0xfeff,
    ).joinToString("") { it.toChar().toString() }

    @Test
    fun bioMark_isSixteenInvisibleCharactersThatReadBack() {
        val mark = BioMark.block
        assertEquals(16, mark.length)
        assertTrue(mark.all(BioMark::isInvisible))
        assertTrue(mark.startsWith(BioMark.OPEN) && mark.endsWith(BioMark.CLOSE))
        assertEquals(BioMark.Mark(BioMark.VERSION, emptyMap()), BioMark.parts(mark + "שלום").mark)
        assertEquals("שלום", BioMark.visible(mark + "שלום"))
        // Room for later looks: fields read back, and a reader that doesn't know one still sees the mark.
        val colored = BioMark.encode(mapOf(BioMark.Tags.NAME_COLOR to listOf(0x5a, 0x6b, 0xd0)))
        assertEquals(mapOf(BioMark.Tags.NAME_COLOR to listOf(0x5a, 0x6b, 0xd0)), BioMark.parts(colored).mark?.fields)
        // A damaged one (a digit gone) isn't a mark, and doesn't show either.
        val damaged = mark.removeRange(4, 5)
        assertFalse(BioMark.has(damaged + "x"))
        assertEquals("x", BioMark.visible(damaged + "x"))
    }

    @Test
    fun bioMark_sitsAfterStipsPlusPlusAndKeepsItsBlock() {
        val text = "חיה ותן לחיות"
        val marked = BioMark.withMark(plusPlus + text)
        assertEquals("Stips++'s block stays first, as it was", plusPlus + BioMark.block + text, marked)
        val parts = BioMark.parts(marked)
        assertEquals(plusPlus, parts.plusPlus)
        assertEquals(text, parts.text)
        assertTrue(BioMark.has(marked))
        assertEquals("taking ours out leaves theirs", plusPlus + text, BioMark.withoutMark(marked))
        assertEquals("without Stips++, first", BioMark.block + text, BioMark.withMark(text))
        assertEquals("already there: as it is", marked, BioMark.withMark(marked))
        // A Stips++ block that lost its end doesn't swallow ours.
        val cut = plusPlus.dropLast(1)
        assertEquals(text, BioMark.visible(cut + BioMark.block + text))
        assertTrue(BioMark.has(cut + BioMark.block + text))
        // Ours found elsewhere (something got in front) goes back to its place on the next save.
        assertEquals(BioMark.block + "שלום", BioMark.withMark("שלום" + BioMark.block))
    }

    @Test
    fun bioMark_editorAndPromoKeepTheBlocks() {
        val bio = plusPlus + BioMark.block + "ישן"
        assertEquals(plusPlus + BioMark.block + "חדש", BioMark.compose(bio, "חדש", marked = true))
        assertEquals("the switch off", plusPlus + "חדש", BioMark.compose(bio, "חדש", marked = false))
        assertEquals("no words: no mark (the site would hide the profile's quote)", plusPlus, BioMark.compose(bio, "", marked = true))
        assertEquals(BioPromo.BIO_MAX - 30 - 16, BioMark.roomFor(bio, marked = true))
        assertEquals(BioPromo.BIO_MAX - 30, BioMark.roomFor(bio, marked = false))
        assertTrue("the old line still counts", BioMark.recognized("גם אני משתמש בסטיפס+\n" + BioPromo.LINK))
        assertTrue(BioMark.recognized(bio))
        assertFalse("Stips++ alone isn't Stips+", BioMark.recognized(plusPlus + "שלום"))
    }

    @Test
    fun bioMarkSync_addsWhenThereIsRoomAndWords() {
        assertEquals(BioMark.block + "שלום", BioMarkSync.next("שלום", wanted = true))
        assertNull("already marked", BioMarkSync.next(BioMark.block + "שלום", wanted = true))
        assertNull("an empty bio waits for words", BioMarkSync.next(null, wanted = true))
        assertNull("Stips++ alone, no words", BioMarkSync.next(plusPlus, wanted = true))
        assertNull("no room: next time", BioMarkSync.next("א".repeat(BioPromo.BIO_MAX - 10), wanted = true))
        assertEquals("the switch off takes it out", "שלום", BioMarkSync.next(BioMark.block + "שלום", wanted = false))
        assertNull(BioMarkSync.next("שלום", wanted = false))
    }

    @Test
    fun userBadges_keepWhetherTheyUseStipsPlus() {
        val entry = UserBadges.Entry(setOf("moderator"), true, 5L, stipsPlus = true)
        assertEquals(entry, UserBadges.decode(UserBadges.encode(entry)))
        assertEquals(false, UserBadges.decode(UserBadges.encode(entry.copy(stipsPlus = false)))?.stipsPlus)
        assertNull("an entry from before v0.27: not read yet", UserBadges.decode("moderator|f|5")?.stipsPlus)
    }

    // --- What other Stips apps write (D-214 to D-216) ---

    private fun installNames() = CompatText.install(
        mapOf(
            "לב_אדום" to "\u2764\uFE0F",
            "פרצוף_עם_דמעות_שמחה" to "\uD83D\uDE02",
            "אגודל_למעלה" to "\uD83D\uDC4D",
            "גוון_עור_בינוני" to "\uD83C\uDFFD",
            "איש" to "\uD83D\uDC68",
            "אישה" to "\uD83D\uDC69",
            "דגל_ישראל" to "\uD83C\uDDEE\uD83C\uDDF1",
        ),
    )

    @Test
    fun compatText_emojiNamesShowAsEmoji() {
        installNames()
        assertEquals("אני \u2764\uFE0F אותך", CompatText.display("אני :לב_אדום: אותך"))
        assertEquals("by hex", "\uD83D\uDE02!", CompatText.display(":1f602:!"))
        assertEquals("joined", "\uD83D\uDC68\u200D\uD83D\uDC69", CompatText.display(":איש__אישה:"))
        assertEquals("a tone after the name", "\uD83D\uDC4D\uD83C\uDFFD", CompatText.display(":אגודל_למעלה_גוון_עור_בינוני:"))
        assertEquals("a flag by its code", "\uD83C\uDDEE\uD83C\uDDF1", CompatText.display(":דגל_il:"))
        assertEquals("a keycap", "1\uFE0F\u20E3", CompatText.display(":מקש_1:"))
        assertEquals("not an emoji's name", "10:30:00 :שלום:", CompatText.display("10:30:00 :שלום:"))
        assertEquals("the closing colon opens the next", "10:30\u2764\uFE0F", CompatText.display("10:30:לב_אדום:"))
        assertEquals("links stay as written", "https://x.co/:לב_אדום:", CompatText.display("https://x.co/:לב_אדום:"))
    }

    @Test
    fun compatText_repeatedLettersAndWhereWordsMoved() {
        installNames()
        assertEquals("כןןןן", CompatText.display("כ(ן*4)"))
        assertEquals("nooooo", CompatText.display("n(o*5)"))
        assertEquals("a math question's stays", "2(x*3) = 6x", CompatText.display("2(x*3) = 6x"))
        assertEquals("(ן*9)", CompatText.display("(ן*9)"))
        val shown = CompatText.decode("^ :לב_אדום: כ(ן*4) סוף")
        assertEquals("^ \u2764\uFE0F כןןןן סוף", shown.text)
        val end = "^ :לב_אדום: כ(ן*4) סוף".indexOf("סוף")
        assertEquals("a span keeps its words", "סוף", shown.text.substring(shown.range(end until end + 3)))
        assertFalse(CompatText.decode("שלום").changed)
    }

    @Test
    fun gifLinks_readStipsPlusPlusPosts() {
        val post = "תראה\nגיף: חתול רוקד · נוסף על ידי סטיפס++\nhttps://media.giphy.com/media/HYhn2apjEJhOCIOibB/giphy.gif\nחח"
        val found = GifLinks.find(post)
        assertEquals(1, found.size)
        val (range, gif) = found.single()
        assertEquals("the line goes with the link", "גיף: חתול רוקד · נוסף על ידי סטיפס++\nhttps://media.giphy.com/media/HYhn2apjEJhOCIOibB/giphy.gif", post.substring(range))
        assertEquals("חתול רוקד", gif.label)
        assertEquals("https://media.giphy.com/media/HYhn2apjEJhOCIOibB/200w.gif", gif.src)
        assertFalse(gif.sticker)
        // The GIF in 424050's message (Wikimedia Commons), a sticker, and links that aren't GIFs.
        val commons = GifLinks.parse("https://commons.wikimedia.org/wiki/File:WP25_Thumbs_Up_-_black.gif")
        assertEquals("https://commons.wikimedia.org/wiki/Special:FilePath/WP25_Thumbs_Up_-_black.gif?width=360", commons?.src)
        assertTrue(GifLinks.parse("https://fonts.gstatic.com/s/e/notoemoji/latest/1f602/512.gif")?.sticker == true)
        assertEquals("https://media.tenor.com/abcdEFGH1234/dance.gif", GifLinks.parse("https://c.tenor.com/abcdEFGH1234/dance.gif")?.src)
        assertNull(GifLinks.parse("https://ibb.co/239K8R9j"))
        assertNull(GifLinks.parse("https://example.com/cat.gif"))
        // In a text: the GIF takes the place of its line and link.
        assertEquals(
            listOf("תראה" to listOf("gif https://media.giphy.com/media/HYhn2apjEJhOCIOibB/200w.gif"), "חח" to emptyList<String>()),
            embedded(post),
        )
    }

    @Test
    fun voteCounts_upAndDownFromCountAndScore() {
        assertEquals(VoteCounts.Split(up = 4, down = 1), VoteCounts.split(5, 3))
        assertEquals(VoteCounts.Split(up = 0, down = 2), VoteCounts.split(2, -2))
        assertNull("numbers that don't add up", VoteCounts.split(4, 3))
        assertNull(VoteCounts.split(1, 3))
        assertNull("Stips didn't say", VoteCounts.split(null, 3))
        assertEquals("a vote added", 6, VoteCounts.countAfter(5, 0, 1))
        assertEquals("one taken back", 4, VoteCounts.countAfter(5, -1, 0))
        assertEquals("changed sides", 5, VoteCounts.countAfter(5, 1, -1))
    }

    @Test
    fun expertJson_tokensForColors() {
        val json = "{\"name\": \"דנה\", \"points\": 93, \"ok\": true}"
        val tokens = ExpertJson.tokens(json).map { (range, token) -> json.substring(range) to token }
        assertTrue(("\"name\"" to ExpertJson.Token.Key) in tokens)
        assertTrue(("\"דנה\"" to ExpertJson.Token.Text) in tokens)
        assertTrue(("93" to ExpertJson.Token.Number) in tokens)
        assertTrue(("true" to ExpertJson.Token.Literal) in tokens)
        assertTrue(("{" to ExpertJson.Token.Punctuation) in tokens)
    }
}
