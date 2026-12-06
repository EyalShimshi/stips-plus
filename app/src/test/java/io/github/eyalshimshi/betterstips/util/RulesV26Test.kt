package io.github.eyalshimshi.betterstips.util

import io.github.eyalshimshi.betterstips.data.Motion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.URLDecoder
import java.time.LocalDate

/**
 * v0.26: searching questions with Stips' own search engine (#51, D-186), its results drawn as the app's rows and
 * ordered by Google (D-188), and the search bar unfolding into the search screen (D-189).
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
}
