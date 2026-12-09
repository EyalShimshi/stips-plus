package io.github.eyalshimshi.betterstips.util

import io.github.eyalshimshi.betterstips.data.ChatDraft
import io.github.eyalshimshi.betterstips.data.ChatDrafts
import io.github.eyalshimshi.betterstips.data.Motion
import io.github.eyalshimshi.betterstips.data.model.Answer
import io.github.eyalshimshi.betterstips.data.model.Author
import io.github.eyalshimshi.betterstips.data.model.Conversation
import io.github.eyalshimshi.betterstips.data.parse.Parsers
import io.github.eyalshimshi.betterstips.ui.chats.ChatRules
import io.github.eyalshimshi.betterstips.ui.components.TextTarget
import io.github.eyalshimshi.betterstips.ui.components.targetsIn
import io.github.eyalshimshi.betterstips.ui.question.AnswerReplies
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLDecoder
import java.time.Instant
import java.time.LocalDate

/**
 * v0.26: searching questions with Stips' own search engine (#51, D-186), its results drawn as the app's rows and
 * ordered by Google (D-188), and the search bar unfolding into the search screen (D-189). Then (D-190 to D-193):
 * imgbb pictures as uploaded (#54), voice notes right below their links, links on thanks walls (#52), and the online
 * shelf from the site's contacts (#53). Then (D-195 to D-197): replying while editing an answer (#56), drafts in chats
 * (#57), and carets in quotes as text.
 */
class RulesV26Test {
    private fun repoFile(path: String): File = listOf(File("../$path"), File(path)).first { it.exists() }

    private fun source(path: String): File = listOf(File("src/main/$path"), File("app/src/main/$path")).first { it.exists() }

    private fun params(url: String): Map<String, String> = url.substringAfter('?').split('&').associate { pair ->
        val (name, value) = pair.split('=', limit = 2)
        name to URLDecoder.decode(value, "UTF-8")
    }

    // --- Where a tap on a result leads ---

    @Test
    fun target_unwrapsGoogleClickCounting() {
        // As the engine's results link (Dec 2026): the result in q, its own %-escapes escaped once more.
        val click = "https://www.google.com/url?client=internal-element-cse&cx=009624935971197767024:h50bn5qyw4s" +
            "&q=https://stips.co.il/ask/12450438/%25D7%259B%25D7%2590%25D7%2591-%25D7%2591%25D7%2598%25D7%259F" +
            "&sa=U&ved=2ahUKEwjX0abc&usg=AOvVaw0abc"
        val target = StipsSearch.target(click)
        assertEquals("https://stips.co.il/ask/12450438/%D7%9B%D7%90%D7%91-%D7%91%D7%98%D7%9F", target)
        assertEquals("opens in the app", 12450438L, Links.questionId(target))
        assertEquals(
            "url= and an escaped address",
            "https://www.stips.co.il/ask/123",
            StipsSearch.target("https://google.co.il/url?sa=t&url=https%3A%2F%2Fwww.stips.co.il%2Fask%2F123#x"),
        )
    }

    @Test
    fun target_leavesEverythingElse() {
        val notWeb = "https://www.google.com/url?q=javascript:alert(1)"
        assertEquals("only a web address comes out", notWeb, StipsSearch.target(notWeb))
        val ad = "https://www.googleadservices.com/pagead/aclk?sa=L&ai=abc&adurl=https://example.com"
        assertEquals(ad, StipsSearch.target(ad))
        val lookalike = "https://www.google.co.ev.il/url?q=https://stips.co.il/ask/1"
        assertEquals("only Google's own addresses", lookalike, StipsSearch.target(lookalike))
        assertEquals("https://stips.co.il/ask/5", StipsSearch.target("https://stips.co.il/ask/5"))
        val empty = "https://www.google.com/url?q=&sa=U"
        assertEquals(empty, StipsSearch.target(empty))
    }

    @Test
    fun isPage_onlyThePageItself() {
        assertTrue(StipsSearch.isPage(StipsSearch.PAGE_URL))
        assertTrue(StipsSearch.isPage(StipsSearch.PAGE_URL + "?q=a&cx=b"))
        assertTrue(StipsSearch.isPage(StipsSearch.PAGE_URL + "#top"))
        assertTrue("the host in capitals", StipsSearch.isPage("https://APPASSETS.androidplatform.net/stipsplus/search.html"))
        assertFalse(StipsSearch.isPage("https://appassets.androidplatform.net/stipsplus/search.html.evil"))
        assertFalse(StipsSearch.isPage("https://appassets.androidplatform.net.evil.com/stipsplus/search.html"))
        assertFalse(StipsSearch.isPage("https://appassets.androidplatform.net/stipsplus/other.html"))
        assertFalse(StipsSearch.isPage("https://appassets.androidplatform.net/STIPSPLUS/search.html"))
        assertFalse("not over http", StipsSearch.isPage("http://appassets.androidplatform.net/stipsplus/search.html"))
        assertFalse(StipsSearch.isPage("https://www.google.com/url?q=" + StipsSearch.PAGE_URL))
    }

    // --- What's searched ---

    @Test
    fun query_oneTidyLine() {
        assertEquals("כאב בטן", StipsSearch.query("  כאב   בטן \n "))
        assertEquals("", StipsSearch.query(" \t "))
        assertEquals(StipsSearch.MAX_QUERY, StipsSearch.query("א".repeat(300)).length)
    }

    @Test
    fun onEnter_hashOpensTheTopicAnythingElseFindsQuestions() {
        assertEquals(StipsSearch.EnterAction.Questions("כאב בטן"), StipsSearch.onEnter(" כאב  בטן "))
        assertEquals(StipsSearch.EnterAction.Topic("מתמטיקה"), StipsSearch.onEnter(" #מתמטיקה "))
        assertEquals(StipsSearch.EnterAction.None, StipsSearch.onEnter("#"))
        assertEquals(StipsSearch.EnterAction.None, StipsSearch.onEnter("   "))
    }

    @Test
    fun remember_newestFirstEachOnce() {
        assertEquals(listOf("a"), StipsSearch.remember(emptyList(), " a "))
        assertEquals("whatever its case", listOf("Abc", "b"), StipsSearch.remember(listOf("b", "abc"), "Abc"))
        val full = (1..StipsSearch.MAX_RECENT).map { "q$it" }
        val next = StipsSearch.remember(full, "new")
        assertEquals(StipsSearch.MAX_RECENT, next.size)
        assertEquals("new", next.first())
        assertEquals("q${StipsSearch.MAX_RECENT - 1}", next.last())
        assertEquals(listOf("x"), StipsSearch.remember(listOf("x"), "  "))
    }

    @Test
    fun forget_deletesTheOneLongPressed() {
        assertEquals(listOf("a", "c"), StipsSearch.forget(listOf("a", "B", "c"), "b"))
        assertEquals(emptyList<String>(), StipsSearch.forget(listOf("a"), "a"))
        assertEquals("nothing else goes", listOf("a"), StipsSearch.forget(listOf("a"), "ab"))
    }

    // --- How Google orders them ---

    @Test
    fun range_endsTodayAndCustomInOrder() {
        val today = LocalDate.of(2026, 3, 1)
        assertNull(StipsSearch.range(SearchTime.Any, today))
        assertEquals("Google knows the day, not the hour", LocalDate.of(2026, 2, 28) to today, StipsSearch.range(SearchTime.Day, today))
        assertEquals(LocalDate.of(2026, 2, 22) to today, StipsSearch.range(SearchTime.Week, today))
        assertEquals(LocalDate.of(2026, 2, 1) to today, StipsSearch.range(SearchTime.Month, today))
        assertEquals(LocalDate.of(2025, 3, 1) to today, StipsSearch.range(SearchTime.Year, today))
        val may1 = LocalDate.of(2025, 5, 1)
        val may12 = LocalDate.of(2025, 5, 12)
        assertEquals("picked backwards", may1 to may12, StipsSearch.range(SearchTime.Custom, today, from = may12, to = may1))
        assertEquals("never past today", may1 to today, StipsSearch.range(SearchTime.Custom, today, from = may1, to = LocalDate.of(2027, 1, 1)))
        assertNull("until both days are picked", StipsSearch.range(SearchTime.Custom, today, from = may1))
    }

    @Test
    fun sortExpression_asTheEngineTakesIt() {
        // Each checked against Stips' engine (SPEC-04 §2.19): its sorting key is the question's date.
        val days = LocalDate.of(2026, 5, 1) to LocalDate.of(2026, 5, 12)
        val sorts = mapOf(
            "" to StipsSearch.sortExpression(SearchOrder.Relevance, null),
            "date:d" to StipsSearch.sortExpression(SearchOrder.Newest, null),
            "date:a" to StipsSearch.sortExpression(SearchOrder.Oldest, null),
            "date:r:20260501:20260512" to StipsSearch.sortExpression(SearchOrder.Relevance, days),
            "date:r:20260501:20260512,date:d" to StipsSearch.sortExpression(SearchOrder.Newest, days),
            "date:r:20260501:20260512,date:a" to StipsSearch.sortExpression(SearchOrder.Oldest, days),
        )
        sorts.forEach { (expected, made) -> assertEquals(expected, made) }
        // The page drops a sort it doesn't recognize: every one the app makes has to pass.
        val page = source("assets/search.html").readText()
        val rule = Regex(Regex("""var SORT = /(.+)/;""").find(page)!!.groupValues[1])
        sorts.values.forEach { assertTrue("the page takes \"$it\"", rule.matches(it)) }
    }

    // --- The page ---

    @Test
    fun pageUrl_carriesTheChoices() {
        val palette = StipsSearch.Palette(
            background = 0xFF101418.toInt(),
            text = 0xFFE0E2E8.toInt(),
            muted = 0xFFC2C7CF.toInt(),
            primary = 0xFF9ECAFF.toInt(),
            onPrimary = 0xFF003258.toInt(),
            surface = 0xFF272A2F.toInt(),
            outline = 0xFF42474E.toInt(),
            secondaryContainer = 0xFF3B4858.toInt(),
            onSecondaryContainer = 0xFFD7E3F7.toInt(),
            dark = true,
        )
        val words = StipsSearch.Words(noResults = "לא נמצאו שאלות", previous = "הקודם", next = "הבא", pageOf = "עמוד {page} מתוך {pages}")
        val url = StipsSearch.pageUrl("כאב  בטן", "date:d", safe = true, english = false, images = true, palette = palette, words = words)
        assertTrue(url.startsWith(StipsSearch.PAGE_URL + "?"))
        assertFalse("spaces are %20, as the page reads them", url.contains("+"))
        val p = params(url)
        assertEquals("כאב בטן", p["q"])
        assertEquals("Stips' own engine", StipsSearch.ENGINE, p["cx"])
        assertEquals("Google sorts", "date:d", p["sort"])
        assertEquals("Stips' safe filter is Google's SafeSearch", "1", p["safe"])
        assertEquals("iw", p["hl"])
        assertEquals("rtl", p["dir"])
        assertEquals("1", p["img"])
        assertEquals("1", p["dark"])
        assertEquals("101418", p["bg"])
        assertEquals("e0e2e8", p["fg"])
        assertEquals("003258", p["onprimary"])
        assertEquals("3b4858", p["sc"])
        assertEquals("d7e3f7", p["onsc"])
        assertEquals("לא נמצאו שאלות", p["none"])
        assertEquals("הקודם", p["prev"])
        assertEquals("הבא", p["next"])
        assertEquals("the page fills in the numbers", "עמוד {page} מתוך {pages}", p["pageof"])
        val english = params(StipsSearch.pageUrl("a", "", safe = false, english = true, images = false, palette = palette.copy(dark = false), words = words))
        assertEquals("", english["sort"])
        assertEquals("0", english["safe"])
        assertEquals("en", english["hl"])
        assertEquals("ltr", english["dir"])
        assertEquals("pictures off in Settings: monograms", "0", english["img"])
        assertEquals("0", english["dark"])
    }

    @Test
    fun scripts_quoteTheQuery() {
        assertEquals("\"a\\\"b\\\\c\\nd\\u2028e\\u003c/script>\"", StipsSearch.jsString("a\"b\\c\nd\u2028e</script>"))
        assertEquals("\"\\u0001\"", StipsSearch.jsString("\u0001"))
        assertEquals(
            "window.stipsPlus && window.stipsPlus.search(\"כאב בטן\",\"date:r:20260501:20260512,date:a\")",
            StipsSearch.searchScript(" כאב\nבטן ", "date:r:20260501:20260512,date:a"),
        )
    }

    @Test
    fun state_fromThePageTitle() {
        assertEquals(StipsSearch.PageState.Loading, StipsSearch.state("loading:0"))
        assertEquals(StipsSearch.PageState.Done, StipsSearch.state("done:4"))
        assertEquals(StipsSearch.PageState.Error, StipsSearch.state("error:1"))
        assertNull(StipsSearch.state("Google"))
        assertNull(StipsSearch.state(null))
    }

    @Test
    fun page_resultsOnlyOpeningInTheApp() {
        val page = source("assets/search.html").readText()
        assertTrue(page.contains("tag: 'searchresults-only'"))
        assertTrue("a tap reaches the app, which opens it", page.contains("linkTarget: '_self'"))
        assertTrue(page.contains("safeSearch: params.get('safe') === '0' ? 'off' : 'active'"))
        assertTrue(page.contains("window.stipsPlus = {"))
        assertTrue("no \"Search on Google\" link", page.contains("#results .gcsc-more-maybe-branding-root { display: none !important; }"))
        // Google's documented hooks: it sorts (sort_by), the app's chips stand for its own, and phones get the full results.
        assertTrue(page.contains("sort_by: sort,"))
        assertTrue(page.contains("enableOrderBy: false,"))
        assertTrue(page.contains("mobileLayout: 'disabled',"))
        assertTrue("results drawn as the app's rows", page.contains("ready: function (name, query, promos, found, div) {"))
    }

    // --- The search bar unfolding into the search screen ---

    @Test
    fun motion_searchUnfoldsInLessAndOldSavesGetIt() {
        assertTrue("\"Less\" keeps it (the owner's call)", Motion.LESS.search)
        assertFalse(Motion.OFF.search)
        assertTrue("saved before it existed: on", Motion.fromBits(0b11111).search)
        assertFalse("saved off since", Motion.fromBits(Motion.FULL.copy(search = false).toBits()).search)
    }

    @Test
    fun page_noBridgeIntoTheApp() {
        val code = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val bridges = code.walk().filter { it.extension == "kt" && it.readText().contains("addJavascriptInterface(") }.map { it.name }.toList()
        assertEquals(emptyList<String>(), bridges)
        val web = source("java/io/github/eyalshimshi/betterstips/ui/search/SearchWebView.kt").readText()
        assertTrue(web.contains("allowFileAccess = false"))
        assertTrue(web.contains("allowContentAccess = false"))
        assertTrue(web.contains("MIXED_CONTENT_NEVER_ALLOW"))
        val history = source("java/io/github/eyalshimshi/betterstips/data/SearchHistory.kt").readText()
        assertTrue("recent searches never leave the phone", history.contains("File(context.noBackupFilesDir,"))
    }

    @Test
    fun docs_sayGoogleSeesWhatsSearched() {
        val security = repoFile("SECURITY.md").readText()
        assertTrue(security.contains("cse.google.com"))
        assertTrue(security.contains(StipsSearch.ENGINE))
    }

    // --- Pictures from imgbb as they were uploaded (#54) ---

    @Test
    fun imgbbPage_namesThePictureAsUploaded() {
        val page = ImageLinks.classify("https://ibb.co/cX6C5D4n") as ImageLinks.Source.ImgbbPage
        assertEquals("https://ibb.co/cX6C5D4n", page.pageUrl)
        // The head of that page (Dec 2026): og:image is the upload (1440x3120); the viewer's own img is imgbb's medium
        // copy (295x639), the one its oEmbed answer names.
        val head = """
            <meta property="og:image" content="https://i.ibb.co/5xrnDBbH/Screenshot-20261122-203444-Stips.png" />
            <meta property="og:image:width" content="1440" />
            <link rel="image_src" href="https://i.ibb.co/5xrnDBbH/Screenshot-20261122-203444-Stips.png">
            <img src="https://i.ibb.co/6JH1hgjC/Screenshot-20261122-203444-Stips.png" alt="" width="1440" height="3120">
        """.trimIndent()
        assertEquals("https://i.ibb.co/5xrnDBbH/Screenshot-20261122-203444-Stips.png", ImageLinks.fromPage(head)?.imageUrl)
        assertEquals(
            "attributes either way round",
            "https://i.ibb.co/a/b.jpg",
            ImageLinks.fromPage("""<META content='https://i.ibb.co/a/b.jpg' property='og:image'>""")?.imageUrl,
        )
        assertEquals(
            "its image_src when there's no og:image",
            "https://i.ibb.co/a/c.png",
            ImageLinks.fromPage("""<link rel="image_src" href="https://i.ibb.co/a/c.png">""")?.imageUrl,
        )
        assertNull("og:image:width isn't og:image", ImageLinks.fromPage("""<meta property="og:image:width" content="https://i.ibb.co/a/b.jpg">"""))
        assertNull("only https", ImageLinks.fromPage("""<meta property="og:image" content="http://i.ibb.co/a/b.jpg">"""))
        assertNull("only imgbb's files", ImageLinks.fromPage("""<meta property="og:image" content="https://evil.example/b.jpg">"""))
        assertNull(ImageLinks.fromPage("<html><head></head></html>"))
    }

    // --- A voice note right below its link (the owner's ask, v0.26) ---

    private fun shown(text: String): List<Pair<String, List<String>>> =
        Vocaroo.pieces(text).map { text.substring(it.range) to it.recordings.map { recording -> recording.id } }

    @Test
    fun vocaroo_rowRightBelowItsLink() {
        val a = "https://voca.ro/1lVEipfjSTbW"
        val b = "https://voca.ro/1aaaaaaaaaaa"
        assertEquals("the link stays, its row under it", listOf(a to listOf("1lVEipfjSTbW")), shown(a))
        assertEquals(
            listOf("תקשיבו:\n$a מה דעתכם?" to listOf("1lVEipfjSTbW"), "תודה!" to emptyList<String>()),
            shown("תקשיבו:\n$a מה דעתכם?\n\nתודה!\n"),
        )
        assertEquals(
            "two on one line: both rows under it",
            listOf("$a $b" to listOf("1lVEipfjSTbW", "1aaaaaaaaaaa"), "ok" to emptyList<String>()),
            shown("$a $b\nok"),
        )
        assertEquals("linked again: one row, at the first", listOf(a to listOf("1lVEipfjSTbW"), "שוב $a" to emptyList<String>()), shown("$a\nשוב $a"))
        assertEquals("no recordings: the text as it is", listOf("שלום\nעולם" to emptyList<String>()), shown(" שלום\nעולם\n"))
        val many = (1..4).map { "https://voca.ro/1aaaaaaaaa${it}b" }
        val pieces = shown(many.joinToString("\n"))
        assertEquals(Vocaroo.MAX_PER_TEXT, pieces.count { it.second.isNotEmpty() })
        assertEquals("past the most rows, links stay links", many.last() to emptyList<String>(), pieces.last())
    }

    @Test
    fun replyPointers_stayWithTheirPiece() {
        val targets = listOf(TextTarget(10..12, 1L), TextTarget(2..4, 2L), TextTarget(18..25, 3L))
        assertEquals(listOf(TextTarget(2..4, 1L)), targetsIn(targets, 8..20))
    }

    // --- The online shelf knows all your recent contacts (#53) ---

    private val now: Instant = Instant.parse("2026-12-07T10:00:00Z")

    private fun person(id: Long, online: Boolean = false) = Author("p$id", id, null, anonymous = false, online = online)

    private fun chat(other: Author) = Conversation(other, "m", now, null, 0, false)

    @Test
    fun shelf_addsOnlineContactsBeyondTheLoadedChats() {
        val chats = listOf(chat(person(1, online = true)), chat(person(2)), chat(person(9, online = true)))
        val contacts = listOf(person(2, online = true), person(3, online = true), person(4), person(9, online = true))
        val shelf = ChatRules.onlineShelf(chats, 9L, contacts, onlineAt = mapOf(1L to 1_000L, 2L to 1_000L, 9L to 1_000L), contactsAt = 2_000L)
        assertEquals("the chats' people first, in their order; then the rest; never you", listOf(1L, 2L, 3L), shelf.map { it.userId })
        assertTrue(shelf.all { it.online })
        assertEquals("without contacts, as before", listOf(1L), ChatRules.onlineShelf(chats, 9L).map { it.userId })
    }

    @Test
    fun shelf_theNewerWordSaysWhoIsOnline() {
        // 1 and 2 came on page 1 again at 3 s (a new message), 4 and 5 on page 2 at 1 s, the contacts at 2 s.
        val chats = listOf(chat(person(1, online = true)), chat(person(2)), chat(person(4, online = true)), chat(person(5)))
        val contacts = listOf(person(1), person(2, online = true), person(4), person(5, online = true), person(3, online = true))
        val onlineAt = mapOf(1L to 3_000L, 2L to 3_000L, 4L to 1_000L, 5L to 1_000L)
        assertEquals(
            "page 1 is newer than the contacts; page 2 isn't, whenever page 1 came",
            listOf(1L, 5L, 3L),
            ChatRules.onlineShelf(chats, 9L, contacts, onlineAt, contactsAt = 2_000L).map { it.userId },
        )
        assertEquals(
            "contacts newer than every page",
            listOf(2L, 5L, 3L),
            ChatRules.onlineShelf(chats, 9L, contacts, onlineAt, contactsAt = 4_000L).map { it.userId },
        )
        assertEquals(
            "page 1 again: its people read now, page 2's as before",
            mapOf(1L to 3_000L, 2L to 3_000L, 4L to 1_000L),
            ChatRules.onlineReadAt(mapOf(1L to 1_000L, 4L to 1_000L), listOf(chat(person(1)), chat(person(2))), 3_000L),
        )
    }

    @Test
    fun contacts_fromTheSitesList() {
        // As contacts.most_active answers (Dec 2026, trimmed): user objects, with who's online in item_profile.
        val raw = """[
            {"objType":"user","data":{"id":11,"nickname":"Dana","points":80},"extra":{"item_profile":{"nickname":"Dana","anonflg":false,"userid":11,"photostamp":"123","online":true},"photostamp":"123"}},
            {"objType":"user","data":{"id":12,"nickname":"Noa &amp; Co"},"extra":{"photostamp":"456"}},
            {"objType":"user","data":{"id":11,"nickname":"Dana"},"extra":{"item_profile":{"nickname":"Dana","userid":11,"online":false}}},
            {"objType":"user","data":{"id":13,"nickname":" "},"extra":{"item_profile":{"nickname":" ","userid":13,"online":true}}}
        ]"""
        val people = Parsers.contacts(Json.parseToJsonElement(raw))
        assertEquals("each once, none without a name", listOf(11L, 12L), people.map { it.userId })
        assertTrue(people[0].online)
        assertEquals("123", people[0].photoStamp)
        assertEquals("no item_profile: the user object's own id and name", "Noa & Co", people[1].nickname)
        assertFalse(people[1].online)
        assertEquals("456", people[1].photoStamp)
    }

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
