package io.github.eyalshimshi.betterstips.ui.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import io.github.eyalshimshi.betterstips.util.SearchLook
import io.github.eyalshimshi.betterstips.util.SearchStart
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
 * What a search can be, as rows under what's typed (#51): its questions and its topic, in the order [start] gives them
 * ("#" first: the topic only), topics Stips suggests, and people. With nothing typed: the recent searches.
 */
@Composable
fun SearchSuggestions(
    text: String,
    start: SearchStart,
    found: SearchLookup.Found,
    recent: List<String>,
    onQuestions: (String) -> Unit,
    onTopic: (String) -> Unit,
    onProfile: (Long) -> Unit,
    onClearRecent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val trimmed = text.trim()
    val topicsOnly = trimmed.startsWith("#")
    val asked = StipsSearch.query(trimmed.removePrefix("#"))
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
            recent.forEach { past -> SuggestionRow(Icons.Outlined.History, past) { onQuestions(past) } }
        }
        if (asked.isNotEmpty()) TypedSuggestions(asked, topicsOnly, start, found, onQuestions, onTopic, onProfile)
    }
}

/** The rows for [asked]: its questions and its topic, then suggested topics and people. */
@Composable
private fun TypedSuggestions(
    asked: String,
    topicsOnly: Boolean,
    start: SearchStart,
    found: SearchLookup.Found,
    onQuestions: (String) -> Unit,
    onTopic: (String) -> Unit,
    onProfile: (Long) -> Unit,
) {
    Column {
        val questionsRow: @Composable () -> Unit = {
            SuggestionRow(Icons.Filled.Search, stringResource(R.string.search_questions_for, asked)) { onQuestions(asked) }
        }
        val topicRow: @Composable () -> Unit = {
            SuggestionRow(Icons.Filled.Tag, stringResource(R.string.topic_title, asked)) { onTopic(asked) }
        }
        when {
            topicsOnly -> topicRow()
            start == SearchStart.TopicFirst -> {
                topicRow()
                questionsRow()
            }
            else -> {
                questionsRow()
                topicRow()
            }
        }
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
 * Search (#51, v0.26): questions, found by Stips' own search engine. With [tabs] it opens on recent searches and
 * suggestions as you type, then shows Questions | Topics | People for what's searched; without, it opens on
 * [initialQuery]'s questions. Editing the search shows the suggestions again; Back goes back to the results.
 */
@Composable
fun SearchScreen(
    initialQuery: String,
    tabs: Boolean,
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
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var focusedOnce by rememberSaveable { mutableStateOf(false) }
    val editing = submitted.isEmpty() || text != submitted
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val fieldColor = MaterialTheme.colorScheme.surfaceContainerHigh

    fun search(asked: String) {
        val clean = StipsSearch.query(asked)
        if (clean.isEmpty()) return
        container.searchHistory.add(clean)
        text = clean
        submitted = clean
        tab = 0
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

    // Topics and people: for what's typed, and for what's searched when its tabs show.
    LaunchedEffect(text, editing) {
        when {
            editing -> lookup.lookUp(text, TYPING_MS)
            tabs -> lookup.lookUp(submitted, 0L)
        }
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
                    .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BackButton(onBack)
                TextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier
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
                            // Here the Search key always looks for questions ("#topic" opens the topic).
                            when (val action = StipsSearch.onEnter(text, SearchStart.Screen)) {
                                is StipsSearch.EnterAction.Questions -> search(action.query)
                                is StipsSearch.EnterAction.Topic -> openTopic(action.name)
                                StipsSearch.EnterAction.None -> Unit
                            }
                        },
                    ),
                )
                LookMenu(look = settings.searchLook, onLook = { look -> container.settings.update { it.copy(searchLook = look) } })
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
        when {
            editing -> Column(
                body
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
            ) {
                SearchSuggestions(
                    text = text,
                    start = settings.searchStart,
                    found = found,
                    recent = recent,
                    onQuestions = ::search,
                    onTopic = ::openTopic,
                    onProfile = ::openProfile,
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
            tabs -> Column(body) {
                PrimaryTabRow(selectedTabIndex = tab) {
                    listOf(R.string.search_questions, R.string.search_topics, R.string.search_people).forEachIndexed { index, label ->
                        Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(label)) })
                    }
                }
                val content = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                when (tab) {
                    0 -> QuestionResults(submitted, settings.searchLook, content)
                    1 -> TopicResults(submitted, found, ::openTopic, content)
                    else -> PeopleResults(submitted, found, ::openProfile, content)
                }
            }
            else -> QuestionResults(submitted, settings.searchLook, body)
        }
    }
}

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

/** ⋮ on the results: how they look (#51, being tried out). */
@Composable
private fun LookMenu(look: SearchLook, onLook: (SearchLook) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more_actions))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            GroupTitle(stringResource(R.string.search_look), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            SearchLook.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(searchLookLabel(option))) },
                    onClick = {
                        open = false
                        onLook(option)
                    },
                    trailingIcon = if (option == look) ({ Icon(Icons.Filled.Check, contentDescription = null) }) else null,
                )
            }
        }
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

@Composable
private fun SuggestionRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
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

fun searchLookLabel(look: SearchLook): Int = when (look) {
    SearchLook.Rows -> R.string.search_look_rows
    SearchLook.Cards -> R.string.search_look_cards
    SearchLook.Compact -> R.string.search_look_compact
}

fun searchStartLabel(start: SearchStart): Int = when (start) {
    SearchStart.QuestionsFirst -> R.string.search_start_questions
    SearchStart.TopicFirst -> R.string.search_start_topic
    SearchStart.Screen -> R.string.search_start_screen
}

/** How long typing pauses before topics and people are looked up, as Home's people search did. */
const val TYPING_MS = 400L

private const val MIN_LENGTH = 2
private const val CACHE_SIZE = 30
private const val MAX_TOPICS = 8
private const val MAX_PEOPLE = 5
