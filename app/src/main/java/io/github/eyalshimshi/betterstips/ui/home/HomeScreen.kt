package io.github.eyalshimshi.betterstips.ui.home

import io.github.eyalshimshi.betterstips.ui.components.AnonymousModeDialog
import io.github.eyalshimshi.betterstips.ui.components.AnonymousModeButton
import io.github.eyalshimshi.betterstips.ui.search.SearchLookup
import io.github.eyalshimshi.betterstips.ui.search.SearchSuggestions
import io.github.eyalshimshi.betterstips.ui.search.TYPING_MS
import io.github.eyalshimshi.betterstips.util.SearchStart
import io.github.eyalshimshi.betterstips.util.StipsSearch
import androidx.compose.runtime.remember
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import coil.compose.AsyncImage
import io.github.eyalshimshi.betterstips.R
import io.github.eyalshimshi.betterstips.data.AppSettings
import io.github.eyalshimshi.betterstips.data.HomeLayout
import io.github.eyalshimshi.betterstips.data.StipsRepository
import io.github.eyalshimshi.betterstips.data.api.ApiException
import io.github.eyalshimshi.betterstips.data.api.RateGuard
import io.github.eyalshimshi.betterstips.data.model.Channel
import io.github.eyalshimshi.betterstips.data.model.FeedQuery
import io.github.eyalshimshi.betterstips.data.model.FeedSort
import io.github.eyalshimshi.betterstips.data.model.HotWindow
import io.github.eyalshimshi.betterstips.data.model.Question
import io.github.eyalshimshi.betterstips.util.AutoRefresh
import io.github.eyalshimshi.betterstips.util.UpdateRules
import io.github.eyalshimshi.betterstips.ui.updates.UpdateCard
import io.github.eyalshimshi.betterstips.util.SwipeSide
import io.github.eyalshimshi.betterstips.util.TutorialRules
import io.github.eyalshimshi.betterstips.data.QuestionSwipe
import io.github.eyalshimshi.betterstips.data.Tutorials
import io.github.eyalshimshi.betterstips.ui.question.LocalQuestionActions
import io.github.eyalshimshi.betterstips.ui.feeds.TagFeedViewModel
import io.github.eyalshimshi.betterstips.ui.question.questionSwipeLabel
import io.github.eyalshimshi.betterstips.ui.components.LocalQuestionRowHint
import io.github.eyalshimshi.betterstips.ui.components.LocalTipsAllowed
import io.github.eyalshimshi.betterstips.ui.components.PEEK_TOTAL_MS
import io.github.eyalshimshi.betterstips.ui.components.QuestionRowHint
import io.github.eyalshimshi.betterstips.ui.components.SwipeHint
import io.github.eyalshimshi.betterstips.ui.components.TIP_DELAY_MS
import io.github.eyalshimshi.betterstips.ui.components.TIP_SHOW_MS
import io.github.eyalshimshi.betterstips.ui.components.TIP_WAIT_MS
import io.github.eyalshimshi.betterstips.ui.components.TipPill
import io.github.eyalshimshi.betterstips.ui.components.TipState
import io.github.eyalshimshi.betterstips.ui.components.rememberTipState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import io.github.eyalshimshi.betterstips.ui.components.LocalAppContainer
import io.github.eyalshimshi.betterstips.ui.components.LocalUnreadCounts
import io.github.eyalshimshi.betterstips.ui.components.QuestionMetaRow
import io.github.eyalshimshi.betterstips.ui.components.ScrollToTopOnReselect
import io.github.eyalshimshi.betterstips.ui.components.RefreshOnEnter
import io.github.eyalshimshi.betterstips.ui.Routes
import io.github.eyalshimshi.betterstips.ui.components.answersText
import io.github.eyalshimshi.betterstips.ui.components.appViewModel
import io.github.eyalshimshi.betterstips.ui.components.asApiException
import io.github.eyalshimshi.betterstips.ui.components.pinsText
import io.github.eyalshimshi.betterstips.ui.feed.FeedFilters
import io.github.eyalshimshi.betterstips.ui.feed.FeedViewModel
import io.github.eyalshimshi.betterstips.ui.feed.QuestionList
import io.github.eyalshimshi.betterstips.ui.theme.LocalAppSettings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HotStripState(
    val items: List<Question> = emptyList(),
    val loading: Boolean = true,
    val error: ApiException? = null,
    /** Counts the lists that arrived; each new one brings the row back to the first card (#12). */
    val version: Int = 0,
)

/** The hottest questions shown as big cards on Home; the screen shows as many as the reader chose (#8). */
class HotStripViewModel(private val repository: StipsRepository) : ViewModel() {
    private val _state = MutableStateFlow(HotStripState())
    val state: StateFlow<HotStripState> = _state.asStateFlow()
    private var loadedFor: FeedQuery? = null
    private var job: Job? = null
    private var loadedAt = 0L

    /**
     * [quiet]: coming back to Home (v0.16) leaves the row where it was unless the hot list changed; a refresh by hand
     * brings it back to the first card (#12).
     */
    fun load(channelName: String?, window: HotWindow, force: Boolean = false, quiet: Boolean = false) {
        val query = FeedQuery(sort = FeedSort.Hot, window = window, channelName = channelName).normalized()
        if (!force && loadedFor == query) return
        loadedFor = query
        job?.cancel()
        job = viewModelScope.launch {
            _state.update { it.copy(loading = true, error = null) }
            try {
                val list = repository.feedPage(query, 1)
                loadedAt = System.currentTimeMillis()
                _state.update {
                    val same = quiet && it.items.map(Question::id) == list.map(Question::id)
                    HotStripState(items = list, loading = false, version = if (same) it.version else it.version + 1)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.asApiException()) }
            }
        }
    }

    /** Coming back to Home (v0.16): the hot list again, unless it's loading or came in moments ago. */
    fun refreshIfStale(channelName: String?, window: HotWindow) {
        if (_state.value.loading || !AutoRefresh.due(loadedAt, System.currentTimeMillis())) return
        load(channelName, window, force = true, quiet = true)
    }
}

@Composable
fun HomeScreen(
    onOpenQuestion: (Long) -> Unit,
    onOpenTopic: (String) -> Unit,
    onSearchQuestions: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenHot: () -> Unit,
    onAsk: (Int?) -> Unit,
    onOpenProfile: (Long) -> Unit,
) {
    val container = LocalAppContainer.current
    // The New list waits until it's shown, so the website-like layout doesn't spend a request on it (#8).
    val feedVm = appViewModel { FeedViewModel(it.repository, FeedQuery(), useCache = true, autoLoad = false) }
    val hotVm = appViewModel { HotStripViewModel(it.repository) }
    val sectionsVm = appViewModel { HomeSectionsViewModel(it.repository, it.session) }
    val state by feedVm.state.collectAsStateWithLifecycle()
    val query by feedVm.query.collectAsStateWithLifecycle()
    val hot by hotVm.state.collectAsStateWithLifecycle()
    val sections by sectionsVm.state.collectAsStateWithLifecycle()
    val channels by container.channels.channels.collectAsStateWithLifecycle()
    val settings = LocalAppSettings.current
    // A newer Stips+ on GitHub (#25), offered at the top.
    val update by container.updates.state.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    // Home's layout (#8) picks what shows under the hot questions when Home opens; a switch there shows the other (#44):
    // the new questions or today's topics. A channel, or the Unanswered category (#37), is a list of new questions of
    // its own, without the switch; Unanswered also without the hot questions: they have answers.
    val layout = settings.homeLayout
    // One of your feeds (#40), picked in the channel row when Settings → Feeds puts them there: its own list instead.
    val tagFeeds by container.tagFeeds.feeds.collectAsStateWithLifecycle()
    var homeFeedId by rememberSaveable { mutableStateOf<String?>(null) }
    val homeFeed = if (settings.feedChipsOnHome && settings.showChannelChips) tagFeeds.firstOrNull { it.id == homeFeedId } else null
    val homeFeedVm = homeFeed?.let { feed -> appViewModel(key = "home-feed-" + feed.id) { TagFeedViewModel(it.tagLists, it.repository, feed) } }
    val canSwitch = homeFeed == null && query.channelName == null && !query.unanswered
    var topicsPicked by rememberSaveable(layout) { mutableStateOf(layout == HomeLayout.LikeWebsite) }
    val showsSections = canSwitch && topicsPicked
    val showsHot = homeFeed == null && layout != HomeLayout.NewOnly && !query.unanswered
    val showsNew = homeFeed == null && !showsSections
    fun loadsNew(next: FeedQuery) = !(topicsPicked && next.channelName == null && !next.unanswered)

    // Tapping Home again scrolls back to the top (v0.12) and reloads it, like entering it again (v0.13, #10).
    ScrollToTopOnReselect(Routes.HOME, listState) {
        when {
            homeFeedVm != null -> homeFeedVm.refresh()
            showsSections -> sectionsVm.refresh()
            else -> feedVm.refresh()
        }
        if (showsHot) hotVm.load(query.channelName, settings.hotWindow, force = true)
    }

    // Entering Home from the bottom bar, or coming back to the app on it, brings it up to date (v0.16): the hot
    // questions again, and new questions on top of the list as Live adds them, so what you were reading stays put.
    RefreshOnEnter(Routes.HOME) {
        if (homeFeedVm != null) {
            homeFeedVm.onEnter()
            return@RefreshOnEnter
        }
        if (showsHot) hotVm.refreshIfStale(query.channelName, settings.hotWindow)
        if (showsSections) {
            // The sections start over on a refresh, so only from the top.
            if (listState.firstVisibleItemIndex <= 1) sectionsVm.refreshIfStale()
        } else if (feedVm.isStale()) {
            val atTop = listState.firstVisibleItemIndex <= 3
            if (feedVm.pollNew() > 0 && atTop) {
                if (settings.motion.scrolls) listState.animateScrollToItem(0) else listState.scrollToItem(0)
            }
        }
    }

    LaunchedEffect(showsNew) { if (showsNew) feedVm.ensureLoaded() }
    LaunchedEffect(homeFeed) {
        if (homeFeed != null && homeFeedVm != null) {
            homeFeedVm.update(homeFeed)
            homeFeedVm.ensureLoaded()
        }
    }
    // A feed on Home takes in newer lists only while Home's top is on screen (v0.24), as in the Feeds tab.
    LaunchedEffect(homeFeedVm, listState) {
        val vm = homeFeedVm ?: return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex == 0 }.collect { vm.setAtTop(it) }
    }
    LaunchedEffect(showsSections) { if (showsSections) sectionsVm.ensureLoaded() }
    LaunchedEffect(query.channelName, showsHot, settings.hotWindow) {
        if (showsHot) hotVm.load(query.channelName, settings.hotWindow)
    }
    // With the chips hidden there's no way to leave a channel (or Unanswered, #37), so hiding them goes back to all of Stips.
    LaunchedEffect(settings.showChannelChips) {
        if (!settings.showChannelChips && (query.channelName != null || query.unanswered)) {
            val all = query.copy(channelName = null, unanswered = false)
            feedVm.setQuery(all, loadNow = loadsNew(all))
        }
    }
    var liveSheet by rememberSaveable { mutableStateOf(false) }
    var anonymousDialog by rememberSaveable { mutableStateOf(false) }

    // Live: while Home is on screen, new questions slide in on top at the chosen rate (5–30 s). Failures slow it
    // down, and it skips its turn when the request budget is low or Stips paused the phone (#3, #4, #5).
    LaunchedEffect(settings.autoRefreshNew, settings.liveIntervalSeconds, query, showsNew) {
        if (!settings.autoRefreshNew || !showsNew) return@LaunchedEffect
        val seconds = settings.liveIntervalSeconds
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var misses = 0
            while (true) {
                delay(AppSettings.liveDelayMs(seconds, misses))
                // Live gives way to what the user does, and stops during a pause (#5).
                if (!RateGuard.allowBackground()) continue
                val atTop = listState.firstVisibleItemIndex <= 3
                val added = feedVm.pollNew()
                misses = if (added < 0) misses + 1 else 0
                if (added > 0 && atTop) listState.animateScrollToItem(0)
            }
        }
    }

    // Tips (#28), as Home shows: what swiping a question does, to the right and then to the left (as picked in Settings),
    // on the first question in sight that it applies to; then the long press on Live.
    val tutorials = container.tutorials
    val tipsAllowed = LocalTipsAllowed.current
    val questionActions = LocalQuestionActions.current
    var rowHint by remember { mutableStateOf<QuestionRowHint?>(null) }
    val liveTip = rememberTipState()
    val rightTipText = stringResource(R.string.tip_swipe_right, stringResource(questionSwipeLabel(settings.swipeRight)))
    val leftTipText = stringResource(R.string.tip_swipe_left, stringResource(questionSwipeLabel(settings.swipeLeft)))
    val liveTipText = stringResource(R.string.tip_live_options)
    val shownQuestions by rememberUpdatedState(if (showsSections) sections.sections.flatMap { it.questions } else state.items)
    LaunchedEffect(tipsAllowed) {
        if (!tipsAllowed) return@LaunchedEffect
        val steps = listOf(
            Triple(Tutorials.Tip.HomeSwipeRight, SwipeSide.Right, settings.swipeRight),
            Triple(Tutorials.Tip.HomeSwipeLeft, SwipeSide.Left, settings.swipeLeft),
        ).filter { (tip, _, action) -> action != QuestionSwipe.None && tutorials.due(tip) }
        val liveDue = showsNew && tutorials.due(Tutorials.Tip.LiveOptions)
        if (steps.isEmpty() && !liveDue) return@LaunchedEffect
        // Once questions are on screen.
        withTimeoutOrNull(TIP_WAIT_MS) {
            snapshotFlow { listState.layoutInfo.visibleItemsInfo.any { TutorialRules.questionIdOfKey(it.key) != null } }.first { it }
        } ?: return@LaunchedEffect
        delay(TIP_DELAY_MS)
        for ((tip, side, action) in steps) {
            val byId = shownQuestions.associateBy { it.id }
            val target = listState.layoutInfo.visibleItemsInfo
                .filter { it.offset >= 0 }
                .mapNotNull { TutorialRules.questionIdOfKey(it.key) }
                .firstOrNull { id -> byId[id]?.let { questionActions?.available(it, action) } == true }
                ?: continue
            if (!tutorials.claim(tip)) continue
            rowHint = QuestionRowHint(target, SwipeHint(side, if (side == SwipeSide.Right) rightTipText else leftTipText))
            try {
                delay(PEEK_TOTAL_MS + 300)
            } finally {
                rowHint = null
            }
        }
        if (liveDue && listState.layoutInfo.visibleItemsInfo.any { it.key == "new-header" } && tutorials.claim(Tutorials.Tip.LiveOptions)) {
            try {
                liveTip.show(liveTipText)
                delay(TIP_SHOW_MS)
            } finally {
                liveTip.hide()
            }
        }
    }

    Scaffold(
        topBar = {
            SearchBarRow(
                start = settings.searchStart,
                onSearchQuestions = onSearchQuestions,
                onOpenTopic = onOpenTopic,
                onOpenSearch = onOpenSearch,
                onOpenNotifications = onOpenNotifications,
                onOpenProfile = onOpenProfile,
                anonymousUntil = settings.anonymousUntil,
                onAnonymousMode = { anonymousDialog = true },
            )
        },
        floatingActionButton = {
            val askInChannel = channels.firstOrNull { it.name == query.channelName }?.id
            ExtendedFloatingActionButton(
                text = { Text(stringResource(R.string.ask_fab)) },
                icon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                onClick = { onAsk(askInChannel) },
                expanded = listState.firstVisibleItemIndex == 0,
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        val header: LazyListScope.() -> Unit = {
            if (UpdateRules.SELF_UPDATE && settings.checkUpdates && update.showCard) {
                item(key = "update") {
                    UpdateCard(state = update, onLater = { container.updates.later() })
                }
            }
            if (settings.showChannelChips) {
                item(key = "channels") {
                    FeedFilters(
                        query,
                        channels,
                        showChannels = true,
                        showSort = false,
                        showUnanswered = true,
                        feeds = if (settings.feedChipsOnHome) tagFeeds else emptyList(),
                        selectedFeedId = homeFeed?.id,
                        onFeed = { feed ->
                            homeFeedId = feed.id
                            scope.launch { listState.scrollToItem(0) }
                        },
                        onChange = {
                            homeFeedId = null
                            feedVm.setQuery(it, loadNow = loadsNew(it))
                            scope.launch { listState.scrollToItem(0) }
                        },
                    )
                }
            }
            if (showsHot) {
                item(key = "hot") {
                    HotSection(
                        state = hot,
                        count = settings.hotCount,
                        window = FeedQuery(sort = FeedSort.Hot, window = settings.hotWindow, channelName = query.channelName).normalized().window,
                        channels = channels,
                        onOpen = { onOpenQuestion(it.id) },
                        onSeeAll = onOpenHot,
                        onRetry = { hotVm.load(query.channelName, settings.hotWindow, force = true) },
                    )
                }
            }
            // The New list's heading, or, on all of Stips, the switch between new questions and today's topics (#44).
            item(key = "new-header") {
                NewHeader(
                    title = homeFeed?.label ?: stringResource(if (query.unanswered) R.string.unanswered_questions else R.string.new_questions),
                    // A feed's own Live is in Settings → Feeds.
                    showLive = homeFeed == null,
                    live = settings.autoRefreshNew,
                    seconds = settings.liveIntervalSeconds,
                    tip = liveTip,
                    onToggleLive = { container.settings.update { s -> s.copy(autoRefreshNew = !s.autoRefreshNew) } },
                    onLiveOptions = {
                        tutorials.done(Tutorials.Tip.LiveOptions)
                        liveSheet = true
                    },
                    topics = if (canSwitch) topicsPicked else null,
                    // Both lists keep the same scroll state, so the switch stays where it was tapped.
                    onTopics = { picked -> topicsPicked = picked },
                )
            }
        }
        // Home's tip slides one of the rows (#28).
        CompositionLocalProvider(LocalQuestionRowHint provides rowHint) {
        if (showsSections) {
            HomeSectionsList(
                state = sections,
                channels = channels,
                onOpen = { onOpenQuestion(it.id) },
                onOpenTopic = onOpenTopic,
                onRefresh = {
                    sectionsVm.refresh()
                    if (showsHot) hotVm.load(query.channelName, settings.hotWindow, force = true)
                },
                onLoadMore = { sectionsVm.loadMore() },
                onRetry = { sectionsVm.retry() },
                listState = listState,
                modifier = Modifier.padding(padding),
                header = header,
            )
        } else if (homeFeed != null && homeFeedVm != null) {
            val feedState by homeFeedVm.state.collectAsStateWithLifecycle()
            QuestionList(
                state = feedState,
                channels = channels,
                emptyTitle = stringResource(if (homeFeed.unansweredOnly) R.string.feed_empty_unanswered else R.string.feed_empty),
                onOpen = { onOpenQuestion(it.id) },
                onRefresh = { homeFeedVm.refresh() },
                onLoadMore = { homeFeedVm.loadMore() },
                onRetry = { homeFeedVm.retry() },
                modifier = Modifier.padding(padding),
                listState = listState,
                header = header,
            )
        } else {
            QuestionList(
                state = state,
                channels = channels,
                emptyTitle = stringResource(if (query.unanswered) R.string.empty_unanswered else R.string.empty_feed),
                onOpen = { onOpenQuestion(it.id) },
                onRefresh = {
                    feedVm.refresh()
                    if (showsHot) hotVm.load(query.channelName, settings.hotWindow, force = true)
                },
                onLoadMore = { feedVm.loadMore() },
                onRetry = { feedVm.retry() },
                modifier = Modifier.padding(padding),
                listState = listState,
                header = header,
            )
        }
        }
    }
    if (liveSheet) {
        LiveSheet(settings = settings, onChange = { container.settings.update(it) }, onDismiss = { liveSheet = false })
    }
    if (anonymousDialog) {
        AnonymousModeDialog(
            until = settings.anonymousUntil,
            onSet = { value ->
                container.settings.update { it.copy(anonymousUntil = value) }
                anonymousDialog = false
            },
            onDismiss = { anonymousDialog = false },
        )
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun HotSection(
    state: HotStripState,
    count: Int,
    window: HotWindow,
    channels: List<Channel>,
    onOpen: (Question) -> Unit,
    onSeeAll: () -> Unit,
    onRetry: () -> Unit,
) {
    val shown = state.items.take(count)
    val title = stringResource(
        when (window) {
            HotWindow.Now -> R.string.hot_now
            HotWindow.Today -> R.string.hot_today
            HotWindow.Week -> R.string.hot_week
            HotWindow.Month -> R.string.hot_month
        },
    )
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionTitle(title, Modifier.weight(1f))
            TextButton(onClick = onSeeAll) { Text(stringResource(R.string.see_all)) }
        }
        val error = state.error
        when {
            state.items.isEmpty() && state.loading -> Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                repeat(2) {
                    Box(
                        Modifier
                            .width(280.dp)
                            .height(196.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                }
            }
            state.items.isEmpty() && error != null -> TextButton(onClick = onRetry, modifier = Modifier.padding(horizontal = 8.dp)) {
                Text(stringResource(R.string.hot_failed))
            }
            else -> {
                val rowState = rememberLazyListState()
                // A refresh brings the row back to the hottest question (#12).
                val animate = LocalAppSettings.current.motion.scrolls
                LaunchedEffect(state.version) {
                    if (rowState.firstVisibleItemIndex == 0 && rowState.firstVisibleItemScrollOffset == 0) return@LaunchedEffect
                    if (animate) rowState.animateScrollToItem(0) else rowState.scrollToItem(0)
                }
                LazyRow(
                    state = rowState,
                    flingBehavior = rememberSnapFlingBehavior(rowState),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    itemsIndexed(shown, key = { _, question -> question.id }) { index, question ->
                        HotCard(
                            question = question,
                            rank = index + 1,
                            seed = channels.firstOrNull { it.id == question.channelId }?.seedColor,
                            onClick = { onOpen(question) },
                        )
                    }
                }
            }
        }
    }
}

/** A big card: the cover fills it and the title sits on a dark fade at the bottom. */
@Composable
private fun HotCard(question: Question, rank: Int, seed: Int?, onClick: () -> Unit) {
    val showImages = LocalAppSettings.current.showImages
    val loader = LocalAppContainer.current.imageLoader
    val cover = question.cover
    val withImage = cover != null && showImages
    val tinted = withImage || seed != null
    val plain = if (seed != null) Color(seed) else MaterialTheme.colorScheme.primaryContainer
    val textColor = if (tinted) Color.White else MaterialTheme.colorScheme.onPrimaryContainer
    // Pinned by you (v0.24): a filled pin in the accent, light enough to show on the dark fade.
    val pinned = LocalQuestionActions.current?.isPinned(question) ?: question.userPinned
    val pinCount = (question.pinCount + if (pinned == question.userPinned) 0 else if (pinned) 1 else -1).coerceAtLeast(0)
    val accent = MaterialTheme.colorScheme.primary.let { if (tinted && it.luminance() < 0.4f) MaterialTheme.colorScheme.inversePrimary else it }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = plain),
        modifier = Modifier
            .width(280.dp)
            .height(196.dp),
    ) {
        Box(Modifier.fillMaxSize()) {
            if (cover != null && showImages) {
                AsyncImage(
                    model = cover.largeUrl,
                    contentDescription = null,
                    imageLoader = loader,
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            if (tinted) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.05f),
                                0.45f to Color.Black.copy(alpha = 0.2f),
                                1f to Color.Black.copy(alpha = 0.8f),
                            ),
                        ),
                )
            }
            Text(
                "#$rank",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(12.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Column(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Text(
                    question.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                QuestionMetaRow(question, color = textColor.copy(alpha = 0.9f), pinCount = pinCount, pinned = pinned, pinnedTint = accent)
            }
        }
    }
}

/**
 * "New questions" (or "Unanswered questions", #37) and the Live chip: tap turns Live on or off, long-press sets how
 * often it checks; [tip] says so (#28).
 */
/**
 * The New list's heading and Live. On all of Stips [topics] isn't null and the heading is a switch instead (#44):
 * new questions (with Live) or today's topics, whatever Home's layout opened on.
 */
@Composable
private fun NewHeader(
    title: String,
    live: Boolean,
    seconds: Int,
    tip: TipState,
    onToggleLive: () -> Unit,
    onLiveOptions: () -> Unit,
    topics: Boolean? = null,
    onTopics: (Boolean) -> Unit = {},
    showLive: Boolean = true,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (topics == null) {
                SectionTitle(title, Modifier.weight(1f))
            } else {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    listOf(false, true).forEachIndexed { index, isTopics ->
                        SegmentedButton(
                            selected = topics == isTopics,
                            onClick = { onTopics(isTopics) },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) {
                            Text(stringResource(if (isTopics) R.string.home_view_topics else R.string.home_view_new), maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
            }
            // Live adds new questions as they come, so it's there with them only.
            if (topics != true && showLive) LiveChip(live = live, seconds = seconds, onToggle = onToggleLive, onOptions = onLiveOptions)
        }
        TipPill(tip, Modifier.align(Alignment.End).padding(end = 8.dp), expand = true)
    }
}

/**
 * The pill at the top of Home, as Settings → Home → Search says (#51, v0.26): a search field with rows under it as you
 * type (the questions Stips' search finds, the topic, topics Stips suggests, people) and recent searches while it's
 * empty; or a button that opens the search screen. Then anonymous mode and the notifications bell.
 */
@Composable
private fun SearchBarRow(
    start: SearchStart,
    onSearchQuestions: (String) -> Unit,
    onOpenTopic: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenProfile: (Long) -> Unit,
    anonymousUntil: Long,
    onAnonymousMode: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val container = MaterialTheme.colorScheme.surfaceContainerHigh
    val unread = LocalUnreadCounts.current.notifications
    val app = LocalAppContainer.current
    val typing = start != SearchStart.Screen
    val lookup = appViewModel(key = "home-search") { SearchLookup(it.repository) }
    val found by lookup.found.collectAsStateWithLifecycle()
    // Recent searches show in the empty field once it's tapped; until then they aren't even read.
    val recent = if (typing && focused) app.searchHistory.recent.collectAsStateWithLifecycle().value.take(HOME_RECENT) else emptyList()
    LaunchedEffect(text, typing) { if (typing) lookup.lookUp(text, TYPING_MS) }

    // Off to what was picked: the bar is empty again back on Home.
    fun leave() {
        text = ""
        keyboard?.hide()
        focusManager.clearFocus()
    }
    fun searchQuestions(asked: String) {
        app.searchHistory.add(asked)
        leave()
        onSearchQuestions(asked)
    }
    fun openTopic(name: String) {
        leave()
        onOpenTopic(name)
    }
    fun openProfile(id: Long) {
        leave()
        onOpenProfile(id)
    }

    Column(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!typing) {
                Surface(
                    onClick = onOpenSearch,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                    shape = RoundedCornerShape(28.dp),
                    color = container,
                ) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(16.dp))
                        Text(
                            stringResource(R.string.search_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .onFocusChanged { focused = it.isFocused },
                    placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = if (text.isNotEmpty()) {
                        {
                            IconButton(onClick = { text = "" }) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_clear))
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = container,
                        unfocusedContainerColor = container,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            when (val action = StipsSearch.onEnter(text, start)) {
                                is StipsSearch.EnterAction.Questions -> searchQuestions(action.query)
                                is StipsSearch.EnterAction.Topic -> openTopic(action.name)
                                StipsSearch.EnterAction.None -> Unit
                            }
                        },
                    ),
                )
            }
            AnonymousModeButton(until = anonymousUntil, onClick = onAnonymousMode)
            IconButton(onClick = onOpenNotifications) {
                BadgedBox(
                    badge = {
                        if (unread > 0) Badge { Text(if (unread > 99) "99+" else unread.toString()) }
                    },
                ) {
                    Icon(Icons.Outlined.Notifications, contentDescription = stringResource(R.string.notifications_title))
                }
            }
        }
        if (typing && (text.isNotBlank() || recent.isNotEmpty())) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = container),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                SearchSuggestions(
                    text = text,
                    start = start,
                    found = found,
                    recent = recent,
                    onQuestions = ::searchQuestions,
                    onTopic = ::openTopic,
                    onProfile = ::openProfile,
                    onClearRecent = { app.searchHistory.clear() },
                    modifier = Modifier
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}

/** How many recent searches Home's bar offers; the search screen shows them all. */
private const val HOME_RECENT = 5
