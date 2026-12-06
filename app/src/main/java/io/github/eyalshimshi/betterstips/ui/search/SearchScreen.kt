package io.github.eyalshimshi.betterstips.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.eyalshimshi.betterstips.R
import io.github.eyalshimshi.betterstips.data.StipsRepository
import io.github.eyalshimshi.betterstips.data.model.Author
import io.github.eyalshimshi.betterstips.ui.components.Avatar
import io.github.eyalshimshi.betterstips.ui.components.BackButton
import io.github.eyalshimshi.betterstips.ui.components.LocalAppContainer
import io.github.eyalshimshi.betterstips.ui.components.NameWithMark
import io.github.eyalshimshi.betterstips.ui.components.appViewModel
import io.github.eyalshimshi.betterstips.ui.theme.LocalAppSettings
import io.github.eyalshimshi.betterstips.util.SearchOrder
import io.github.eyalshimshi.betterstips.util.SearchTab
import io.github.eyalshimshi.betterstips.util.SearchTime
import io.github.eyalshimshi.betterstips.util.StipsSearch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Topics and people for a search (#51): Stips' topic suggestions and its people search, each query looked up once. */
class SearchLookup(private val repository: StipsRepository) : ViewModel() {
    /** What was found for [key]: the query, or "#" and a topic when only topics are looked for. */
    data class Found(
        val key: String = "",
        val topics: List<String> = emptyList(),
        val people: List<Author> = emptyList(),
        val loading: Boolean = false,
    )

    private val cache = object : LinkedHashMap<String, Found>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Found>?): Boolean = size > CACHE_SIZE
    }
    private val _found = MutableStateFlow(Found())
    val found: StateFlow<Found> = _found.asStateFlow()
    private var job: Job? = null

    /** Looks [text] up: at once when it was before, otherwise after [waitMs], so typing isn't a request a letter. */
    fun lookUp(text: String, waitMs: Long) {
        val trimmed = text.trim()
        val topicsOnly = trimmed.startsWith("#")
        val query = StipsSearch.query(trimmed.removePrefix("#"))
        val key = if (topicsOnly) "#$query" else query
        val shown = _found.value
        if (key == shown.key) return
        job?.cancel()
        cache[key]?.let {
            _found.value = it
            return
        }
        if (query.length < MIN_LENGTH) {
            _found.value = Found(key)
            return
        }
        // Typing on (or back): what was found so far stays until the new rows come.
        val related = shown.key.isNotEmpty() && (key.startsWith(shown.key) || shown.key.startsWith(key))
        _found.value = if (related) shown.copy(key = key, loading = true) else Found(key, loading = true)
        job = viewModelScope.launch {
            delay(waitMs)
            val (topics, people) = coroutineScope {
                val topics = async { quietly { repository.completeTag(query) } }
                val people = async { if (topicsOnly) emptyList<Author>() else quietly { repository.searchUsers(query) } }
                topics.await() to people.await()
            }
            val result = Found(key, topics.orEmpty(), people.orEmpty())
            // A failed lookup isn't kept: the same query asks again.
            if (topics != null && people != null) cache[key] = result
            if (_found.value.key == key) _found.value = result
        }
    }

    private suspend fun <T> quietly(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/**
 * What a search can be, as rows under what's typed (#51): its questions and its topic ("#" first: the topic only),
 * topics Stips suggests, and people. With nothing typed: the recent searches; a long press on one offers to delete it.
 */
@Composable
private fun SearchSuggestions(
    text: String,
    found: SearchLookup.Found,
    recent: List<String>,
    onSearch: (String) -> Unit,
    onQuestions: (String) -> Unit,
    onTopic: (String) -> Unit,
    onProfile: (Long) -> Unit,
    onForget: (String) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trimmed = text.trim()
    val topicsOnly = trimmed.startsWith("#")
    val asked = StipsSearch.query(trimmed.removePrefix("#"))
    var forgetting by rememberSaveable { mutableStateOf<String?>(null) }
    Column(modifier) {
        if (trimmed.isEmpty() && recent.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GroupTitle(stringResource(R.string.search_recent), Modifier.weight(1f))
                TextButton(onClick = onClearRecent) { Text(stringResource(R.string.action_clear)) }
            }
            recent.forEach { past -> SuggestionRow(Icons.Outlined.History, past, onLongClick = { forgetting = past }) { onSearch(past) } }
        }
        if (asked.isNotEmpty()) TypedSuggestions(asked, topicsOnly, found, onQuestions, onTopic, onProfile)
    }
    forgetting?.let { entry ->
        AlertDialog(
            onDismissRequest = { forgetting = null },
            title = { Text(stringResource(R.string.search_recent_delete)) },
            text = { Text(entry) },
            confirmButton = {
                TextButton(
                    onClick = {
                        forgetting = null
                        onForget(entry)
                    },
                ) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { forgetting = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }
}

/** The rows for [asked]: its questions and its topic, then suggested topics and people. */
@Composable
private fun TypedSuggestions(
    asked: String,
    topicsOnly: Boolean,
    found: SearchLookup.Found,
    onQuestions: (String) -> Unit,
    onTopic: (String) -> Unit,
    onProfile: (Long) -> Unit,
) {
    Column {
        if (!topicsOnly) {
            SuggestionRow(Icons.Filled.Search, stringResource(R.string.search_questions_for, asked)) { onQuestions(asked) }
        }
        SuggestionRow(Icons.Filled.Tag, stringResource(R.string.topic_title, asked)) { onTopic(asked) }
        val topics = found.topics.filterNot { it.equals(asked, ignoreCase = true) }.distinct().take(MAX_TOPICS)
        if (topics.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(topics, key = { it }) { tag ->
                    SuggestionChip(onClick = { onTopic(tag) }, label = { Text(stringResource(R.string.topic_title, tag)) })
                }
            }
        }
        val people = if (topicsOnly) emptyList() else found.people.take(MAX_PEOPLE)
        if (people.isNotEmpty()) {
            GroupTitle(stringResource(R.string.search_people), Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
            people.forEach { person -> PersonRow(person) { person.userId?.let(onProfile) } }
        }
    }
}

/**
 * Search (#51, v0.26), opened from Home's bar, which unfolds into it. It starts on recent searches, then suggestions as
 * you type; a search shows its Questions, Topics and People, on the tab Settings → Home → Search picks. Questions come
 * from Stips' own search engine, ordered and kept by date as the chips over them say (Google does both); each new
 * search starts by relevance, any time. Editing the search shows the suggestions again; Back goes back to the results.
 */
@Composable
fun SearchScreen(
    initialQuery: String,
    onBack: () -> Unit,
    onOpenTopic: (String) -> Unit,
    onOpenProfile: (Long) -> Unit,
) {
    val container = LocalAppContainer.current
    val settings = LocalAppSettings.current
    val lookup = appViewModel(key = "search-lookup") { SearchLookup(it.repository) }
    val found by lookup.found.collectAsStateWithLifecycle()
    val recent by container.searchHistory.recent.collectAsStateWithLifecycle()
    val first = remember { StipsSearch.query(initialQuery) }
    var text by rememberSaveable { mutableStateOf(first) }
    var submitted by rememberSaveable { mutableStateOf(first) }
    var tab by rememberSaveable { mutableIntStateOf(settings.searchTab.ordinal) }
    var order by rememberSaveable { mutableStateOf(SearchOrder.Relevance) }
    var time by rememberSaveable { mutableStateOf(SearchTime.Any) }
    // A custom range's days (epoch days), once picked.
    var from by rememberSaveable { mutableStateOf<Long?>(null) }
    var to by rememberSaveable { mutableStateOf<Long?>(null) }
    var pickingRange by rememberSaveable { mutableStateOf(false) }
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    val editing = submitted.isEmpty() || text != submitted
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val fieldColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val range = remember(time, from, to) {
        StipsSearch.range(time, LocalDate.now(), from?.let(LocalDate::ofEpochDay), to?.let(LocalDate::ofEpochDay))
    }
    val sort = remember(order, range) { StipsSearch.sortExpression(order, range) }

    // Every search starts by relevance, any time (the owner's call), on the tab Settings picks unless [opensOn] says.
    fun search(asked: String, opensOn: SearchTab = settings.searchTab) {
        val clean = StipsSearch.query(asked)
        if (clean.isEmpty()) return
        container.searchHistory.add(clean)
        text = clean
        submitted = clean
        tab = opensOn.ordinal
        order = SearchOrder.Relevance
        time = SearchTime.Any
        from = null
        to = null
        keyboard?.hide()
        focusManager.clearFocus()
    }
    fun openTopic(name: String) {
        keyboard?.hide()
        onOpenTopic(name)
    }
    fun openProfile(id: Long) {
        keyboard?.hide()
        onOpenProfile(id)
    }

    // Topics and people: for what's typed, and for what's searched, for its tabs.
    LaunchedEffect(text, editing) {
        if (editing) lookup.lookUp(text, TYPING_MS) else lookup.lookUp(submitted, 0L)
    }
    BackHandler(enabled = submitted.isNotEmpty() && text != submitted) {
        text = submitted
        keyboard?.hide()
        focusManager.clearFocus()
    }

    Scaffold(
        topBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onBack)
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
                        .searchBarMorph()
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .focusRequester(focusRequester),
                    placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
                    trailingIcon = if (text.isNotEmpty()) {
                        {
                            IconButton(
                                onClick = {
                                    text = ""
                                    focusRequester.requestFocus()
                                },
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_clear))
                            }
                        }
                    } else {
                        null
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = fieldColor,
                        unfocusedContainerColor = fieldColor,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            // The Search key opens the tab Settings picks ("#topic" opens the topic).
                            when (val action = StipsSearch.onEnter(text)) {
                                is StipsSearch.EnterAction.Questions -> search(action.query)
                                is StipsSearch.EnterAction.Topic -> openTopic(action.name)
                                StipsSearch.EnterAction.None -> Unit
                            }
                        },
                    ),
                )
                // Opened to type in: the keyboard comes up, once. Here, where the field is, so it's in place by then.
                LaunchedEffect(Unit) {
                    if (!focusedOnce && first.isEmpty()) {
                        focusedOnce = true
                        focusRequester.requestFocus()
                    }
                }
            }
        },
    ) { padding ->
        val body = Modifier
            .fillMaxSize()
            .padding(padding)
            .consumeWindowInsets(padding)
        if (editing) {
            Column(
                body
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                SearchSuggestions(
                    text = text,
                    found = found,
                    recent = recent,
                    onSearch = { search(it) },
                    onQuestions = { search(it, SearchTab.Questions) },
                    onTopic = ::openTopic,
                    onProfile = ::openProfile,
                    onForget = { container.searchHistory.remove(it) },
                    onClearRecent = { container.searchHistory.clear() },
                )
                if (text.isBlank() && recent.isEmpty()) {
                    Text(
                        stringResource(R.string.search_tip),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }
        } else {
            Column(body) {
                val shown = SearchTab.entries.getOrElse(tab) { SearchTab.Questions }
                PrimaryTabRow(selectedTabIndex = shown.ordinal) {
                    SearchTab.entries.forEach { entry ->
                        Tab(
                            selected = shown == entry,
                            onClick = { tab = entry.ordinal },
                            text = { Text(stringResource(searchTabLabel(entry))) },
                        )
                    }
                }
                val content = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                when (shown) {
                    SearchTab.Questions -> Column(content) {
                        SortChips(
                            order = order,
                            time = time,
                            range = range,
                            onOrder = { order = it },
                            onTime = { picked ->
                                time = picked
                                from = null
                                to = null
                            },
                            onCustomRange = { pickingRange = true },
                        )
                        QuestionResults(
                            submitted,
                            sort,
                            Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        )
                    }
                    SearchTab.Topics -> TopicResults(submitted, found, ::openTopic, content)
                    SearchTab.People -> PeopleResults(submitted, found, ::openProfile, content)
                }
            }
        }
    }
    if (pickingRange) {
        RangeDialog(
            initial = range.takeIf { time == SearchTime.Custom },
            onDismiss = { pickingRange = false },
            onPick = { start, end ->
                pickingRange = false
                time = SearchTime.Custom
                from = start.toEpochDay()
                to = end.toEpochDay()
            },
        )
    }
}

/**
 * Over the question results (#51, v0.26): how Google orders them and which days it keeps, both done by Google on its
 * side; nothing is sorted on the phone. As the answers' sort chip, a choice other than the usual fills its chip.
 */
@Composable
private fun SortChips(
    order: SearchOrder,
    time: SearchTime,
    range: Pair<LocalDate, LocalDate>?,
    onOrder: (SearchOrder) -> Unit,
    onTime: (SearchTime) -> Unit,
    onCustomRange: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MenuChip(
            label = stringResource(searchOrderLabel(order)),
            icon = Icons.AutoMirrored.Filled.Sort,
            iconLabel = stringResource(R.string.search_sort),
            changed = order != SearchOrder.Relevance,
            options = SearchOrder.entries.map { it to stringResource(searchOrderLabel(it)) },
            selected = order,
            onSelect = onOrder,
        )
        MenuChip(
            label = if (time == SearchTime.Custom && range != null) rangeText(range) else stringResource(searchTimeLabel(time)),
            icon = Icons.Outlined.DateRange,
            iconLabel = stringResource(R.string.search_time),
            changed = time != SearchTime.Any,
            options = SearchTime.entries.map { it to stringResource(searchTimeLabel(it)) },
            selected = time,
            // "Custom range…" opens the calendar, again to change the range.
            onSelect = { picked -> if (picked == SearchTime.Custom) onCustomRange() else onTime(picked) },
        )
    }
}

/** A chip that opens its choices, with a check by the one picked; [changed] fills it. */
@Composable
private fun <T> MenuChip(
    label: String,
    icon: ImageVector,
    iconLabel: String,
    changed: Boolean,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box {
        AssistChip(
            onClick = { open = true },
            label = { Text(label, maxLines = 1) },
            leadingIcon = {
                Icon(icon, contentDescription = iconLabel, modifier = Modifier.size(AssistChipDefaults.IconSize))
            },
            trailingIcon = {
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize))
            },
            colors = if (changed) {
                AssistChipDefaults.assistChipColors(
                    containerColor = colors.secondaryContainer,
                    labelColor = colors.onSecondaryContainer,
                    leadingIconContentColor = colors.onSecondaryContainer,
                    trailingIconContentColor = colors.onSecondaryContainer,
                )
            } else {
                AssistChipDefaults.assistChipColors()
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { (option, text) ->
                DropdownMenuItem(
                    text = { Text(text) },
                    onClick = {
                        open = false
                        onSelect(option)
                    },
                    trailingIcon = if (option == selected) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                )
            }
        }
    }
}

/** "Custom range…" (#51, v0.26): the days whose questions to keep, up to today. One day picked is that day alone. */
@Composable
private fun RangeDialog(initial: Pair<LocalDate, LocalDate>?, onDismiss: () -> Unit, onPick: (LocalDate, LocalDate) -> Unit) {
    val today = remember { LocalDate.now() }
    val lastMillis = remember(today) { utcMillis(today) }
    val state = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial?.first?.let(::utcMillis),
        initialSelectedEndDateMillis = initial?.second?.let(::utcMillis),
        yearRange = FIRST_YEAR..today.year,
        selectableDates = remember(lastMillis) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = utcTimeMillis <= lastMillis

                override fun isSelectableYear(year: Int): Boolean = year <= today.year
            }
        },
    )
    val start = state.selectedStartDateMillis
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    if (start != null) {
                        val first = utcDate(start)
                        onPick(first, state.selectedEndDateMillis?.let(::utcDate) ?: first)
                    }
                },
                enabled = start != null,
            ) { Text(stringResource(R.string.action_ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    ) {
        DateRangePicker(state = state, modifier = Modifier.weight(1f))
    }
}

/** A custom range on its chip: "6.5 – 12.5", with the years when it isn't all this year's. */
@Composable
private fun rangeText(range: Pair<LocalDate, LocalDate>): String {
    val thisYear = LocalDate.now().year
    val pattern = if (range.first.year == thisYear && range.second.year == thisYear) "d.M" else "d.M.yy"
    val format = DateTimeFormatter.ofPattern(pattern)
    val start = range.first.format(format)
    return if (range.first == range.second) start else stringResource(R.string.search_time_range, start, range.second.format(format))
}

// The date pickers work in UTC midnights.
private fun utcMillis(day: LocalDate): Long = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun utcDate(millis: Long): LocalDate = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/** The searched words as a topic, then the topics Stips suggests for them. */
@Composable
private fun TopicResults(asked: String, found: SearchLookup.Found, onTopic: (String) -> Unit, modifier: Modifier) {
    val current = found.takeIf { it.key == asked }
    val topics = remember(asked, current) { (listOf(asked) + current?.topics.orEmpty()).distinctBy { it.lowercase() } }
    LazyColumn(modifier) {
        if (current == null || current.loading) item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        items(topics, key = { "#$it" }) { tag -> SuggestionRow(Icons.Filled.Tag, stringResource(R.string.topic_title, tag)) { onTopic(tag) } }
    }
}

/** People whose nickname matches (the site's people search). */
@Composable
private fun PeopleResults(asked: String, found: SearchLookup.Found, onProfile: (Long) -> Unit, modifier: Modifier) {
    val current = found.takeIf { it.key == asked }
    LazyColumn(modifier) {
        when {
            current == null || current.loading -> item(key = "loading") { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            current.people.isEmpty() -> item(key = "none") {
                Text(
                    stringResource(R.string.search_no_people),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        items(current?.people.orEmpty()) { person -> PersonRow(person) { person.userId?.let(onProfile) } }
    }
}

@Composable
private fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier,
    )
}

/** A row to tap; with [onLongClick] (a recent search), a long press too. */
@Composable
private fun SuggestionRow(icon: ImageVector, text: String, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClickLabel = if (onLongClick != null) stringResource(R.string.action_delete) else null,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PersonRow(person: Author, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = person.userId != null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(person, 32.dp, clickable = false)
        Spacer(Modifier.width(12.dp))
        NameWithMark(person, MaterialTheme.typography.bodyLarge, MaterialTheme.colorScheme.onSurface)
    }
}

/** A search tab's name, on the tab and in Settings → Home → Search. */
fun searchTabLabel(tab: SearchTab): Int = when (tab) {
    SearchTab.Questions -> R.string.search_questions
    SearchTab.Topics -> R.string.search_topics
    SearchTab.People -> R.string.search_people
}

private fun searchOrderLabel(order: SearchOrder): Int = when (order) {
    SearchOrder.Relevance -> R.string.search_order_relevance
    SearchOrder.Newest -> R.string.sort_newest
    SearchOrder.Oldest -> R.string.search_order_oldest
}

private fun searchTimeLabel(time: SearchTime): Int = when (time) {
    SearchTime.Any -> R.string.search_time_any
    SearchTime.Day -> R.string.search_time_day
    SearchTime.Week -> R.string.search_time_week
    SearchTime.Month -> R.string.search_time_month
    SearchTime.Year -> R.string.search_time_year
    SearchTime.Custom -> R.string.search_time_custom
}

/** How long typing pauses before topics and people are looked up, as Home's people search did. */
private const val TYPING_MS = 400L

private const val MIN_LENGTH = 2
private const val CACHE_SIZE = 30
private const val MAX_TOPICS = 8
private const val MAX_PEOPLE = 5

/** The first year the custom range offers: Stips' oldest questions are from about then. */
private const val FIRST_YEAR = 2010
