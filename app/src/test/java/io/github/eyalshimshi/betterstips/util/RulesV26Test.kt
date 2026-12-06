package io.github.eyalshimshi.betterstips.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLDecoder

/** v0.26: searching questions with Stips' own search engine (#51, D-186), and the options being tried out (D-187). */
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
    fun onEnter_asEachStartSays() {
        assertEquals(StipsSearch.EnterAction.Questions("כאב בטן"), StipsSearch.onEnter(" כאב  בטן ", SearchStart.QuestionsFirst))
        assertEquals(StipsSearch.EnterAction.Topic("כאב בטן"), StipsSearch.onEnter(" כאב  בטן ", SearchStart.TopicFirst))
        assertEquals(StipsSearch.EnterAction.Questions("כאב בטן"), StipsSearch.onEnter("כאב בטן", SearchStart.Screen))
        SearchStart.entries.forEach { start ->
            assertEquals("# is a topic, $start", StipsSearch.EnterAction.Topic("מתמטיקה"), StipsSearch.onEnter(" #מתמטיקה ", start))
            assertEquals(StipsSearch.EnterAction.None, StipsSearch.onEnter("#", start))
            assertEquals(StipsSearch.EnterAction.None, StipsSearch.onEnter("   ", start))
        }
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
            dark = true,
        )
        val url = StipsSearch.pageUrl("כאב  בטן", SearchLook.Cards, safe = true, english = false, palette = palette, noResults = "לא נמצאו שאלות")
        assertTrue(url.startsWith(StipsSearch.PAGE_URL + "?"))
        assertFalse("spaces are %20, as the page reads them", url.contains("+"))
        val p = params(url)
        assertEquals("כאב בטן", p["q"])
        assertEquals("Stips' own engine", StipsSearch.ENGINE, p["cx"])
        assertEquals("Stips' safe filter is Google's SafeSearch", "1", p["safe"])
        assertEquals("iw", p["hl"])
        assertEquals("rtl", p["dir"])
        assertEquals("cards", p["look"])
        assertEquals("1", p["dark"])
        assertEquals("101418", p["bg"])
        assertEquals("e0e2e8", p["fg"])
        assertEquals("003258", p["onprimary"])
        assertEquals("לא נמצאו שאלות", p["none"])
        val english = params(StipsSearch.pageUrl("a", SearchLook.Rows, safe = false, english = true, palette = palette.copy(dark = false), noResults = ""))
        assertEquals("0", english["safe"])
        assertEquals("en", english["hl"])
        assertEquals("ltr", english["dir"])
        assertEquals("rows", english["look"])
        assertEquals("0", english["dark"])
    }

    @Test
    fun scripts_quoteTheQuery() {
        assertEquals("\"a\\\"b\\\\c\\nd\\u2028e\\u003c/script>\"", StipsSearch.jsString("a\"b\\c\nd\u2028e</script>"))
        assertEquals("\"\\u0001\"", StipsSearch.jsString("\u0001"))
        assertEquals("window.stipsPlus && window.stipsPlus.search(\"כאב בטן\")", StipsSearch.searchScript(" כאב\nבטן "))
        assertEquals("window.stipsPlus && window.stipsPlus.look(\"compact\")", StipsSearch.lookScript(SearchLook.Compact))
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
        val looks = SearchLook.entries.map { it.code }
        assertTrue("every look is drawn", looks.all { page.contains("html.look-$it") })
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
}
