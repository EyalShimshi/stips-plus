package io.github.eyalshimshi.betterstips.ui.question

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.eyalshimshi.betterstips.data.AnonymousAnswers
import io.github.eyalshimshi.betterstips.data.AnswerDraft
import io.github.eyalshimshi.betterstips.data.AnswerDrafts
import io.github.eyalshimshi.betterstips.data.ReadMarks
import io.github.eyalshimshi.betterstips.data.ReplyTargets
import io.github.eyalshimshi.betterstips.data.SessionStore
import io.github.eyalshimshi.betterstips.data.SettingsStore
import io.github.eyalshimshi.betterstips.data.StipsRepository
import io.github.eyalshimshi.betterstips.data.Timings
import io.github.eyalshimshi.betterstips.data.api.ApiException
import io.github.eyalshimshi.betterstips.data.api.RateGuard
import io.github.eyalshimshi.betterstips.data.model.Answer
import io.github.eyalshimshi.betterstips.data.model.AnswerLink
import io.github.eyalshimshi.betterstips.data.model.Question
import io.github.eyalshimshi.betterstips.data.model.QuestionFocus
import io.github.eyalshimshi.betterstips.data.model.UnreadMark
import io.github.eyalshimshi.betterstips.ui.components.asApiException
import io.github.eyalshimshi.betterstips.util.AnswerRules
import io.github.eyalshimshi.betterstips.util.AnswerSort
import io.github.eyalshimshi.betterstips.util.EmojiFilter
import io.github.eyalshimshi.betterstips.util.JumpRules
import io.github.eyalshimshi.betterstips.util.ReplyRefs
import io.github.eyalshimshi.betterstips.util.VoteCounts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class QuestionMessage {
    AnswerPosted, AnswerEdited, AnswerDetached, VoteFailed, ActionFailed, Following, NotFollowing,
    Reported, Hidden, AnswerDeleted, QuestionEdited, QuestionDetached, FlowerSent, ReplyFixed,

    /** An anonymous answer or question detached (#39): it was already anonymous, and now it isn't yours any more. */
    AnswerUnlinked, QuestionUnlinked, AnswerCopied,
}

private data class PendingHide(val objType: String, val id: Long, val authorId: Long?)

data class QuestionUiState(
    val question: Question? = null,
    val answers: List<Answer> = emptyList(),
    val loading: Boolean = true,
    /** Pull to refresh is running (#8). */
    val refreshing: Boolean = false,
    val error: ApiException? = null,
    val answersError: ApiException? = null,
    val loadedInMs: Long? = null,
    val pinned: Boolean = false,
    val pinCount: Int = 0,
    /** Whether the user gets updates on this question; null until known (or when signed out). */
    val following: Boolean? = null,
    val draft: String = "",
    /** Bumped when the app (not the user's typing) replaces the draft, so the field moves its cursor to the end. */
    val draftVersion: Int = 0,
    val anonymous: Boolean = false,
    /** The one link attached to the answer being written (Stips allows one). */
    val draftLink: AnswerLink? = null,
    val linkLoading: Boolean = false,
    /** Answering also turns on updates for the question, like on the site; the user can untick it. */
    val followOnAnswer: Boolean = true,
    /** When set, the composer edits this answer instead of posting a new one. */
    val editing: Answer? = null,
    /**
     * Easy reply (v0.10): the answers this one replies to; the draft opens with the carets pointing at them, stacked one
     * per line. One, or two since v0.27 (a held swipe adds the second).
     */
    val replies: List<Answer> = emptyList(),
    /** Bumped to put the cursor in the composer and open the keyboard. */
    val focusComposer: Int = 0,
    /** An answer to scroll to once: where a notification leads (v0.10). */
    val jump: Long? = null,
    /** Whether the jump lights the answer up: a flower on the user's answer does; new answers get [unread] (v0.13). */
    val jumpGlow: Boolean = false,
    /**
     * The "unread" bar above the first of the new answers a notification led to (v0.13). Only for this visit: gone
     * after a refresh or the user's own answer.
     */
    val unread: UnreadMark? = null,
    val posting: Boolean = false,
    val problem: AnswerRules.Problem? = null,
    val postError: ApiException? = null,
    val message: QuestionMessage? = null,
    /** The question was deleted: the screen closes. */
    val closed: Boolean = false,
    /** Answers that just got a flower from the asker here (the list refreshes in the background). */
    val flowering: Set<Long> = emptySet(),
    /** How the answers are sorted, for this visit only: each visit starts in Stips' order (v0.16). */
    val sort: AnswerSort = AnswerSort.Default,
) {
    /** The first answer this one replies to. */
    val replyTo: Answer? get() = replies.firstOrNull()
}

class QuestionViewModel(
    private val repository: StipsRepository,
    private val session: SessionStore,
    private val settings: SettingsStore,
    private val anonymousAnswers: AnonymousAnswers,
    private val readMarks: ReadMarks,
    private val replyTargets: ReplyTargets,
    private val answerDrafts: AnswerDrafts,
    /** The app's scope: telling Stips about a hide outlives this screen (#18). */
    private val appScope: CoroutineScope,
    private val questionId: Long,
    focus: QuestionFocus?,
) : ViewModel() {
    /** The account answering here, whose draft this is (v0.27). */
    private val account: Long? = session.session.value.userId

    /** The answer that was being written here and not posted (v0.27): it's in the composer again. */
    private val kept: AnswerDraft? = account?.let { answerDrafts.get(it, questionId) }

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<QuestionUiState> = _state.asStateFlow()

    /** Once the user flips the anonymous switch, their choice wins over the automatic default; a kept draft has one. */
    private var anonymousTouched = kept != null

    /** The answers the kept draft replies to (v0.27), until the answers show whether they're still there. */
    private var keptReplies: List<Long> = kept?.replyTo.orEmpty()

    /** The newest answer shown here on the last visit, read before this visit marks its own (v0.10). */
    private val seenBefore: Long? = readMarks.newestSeen(questionId)

    /** Where a notification asked to open; cleared once the answers are there to jump to. */
    private var focusPending: QuestionFocus? = focus
    private var ownershipRetried = false

    /** Moderator lookups for answerers on screen (v0.10): one at a time, paced, within the request budget. */
    private val badgeQueue = Channel<Long>(Channel.UNLIMITED)
    private val badgeAsked = HashSet<Long>()
    private var badgeLookups = 0

    /** Easy replies already corrected on this visit: each at most once. */
    private val fixedReplies = HashSet<Long>()

    /** A hide whose message still offers *Undo* (#18). */
    private var pendingHide: PendingHide? = null

    private fun initialState(): QuestionUiState {
        val cached = repository.cachedQuestion(questionId)
        return QuestionUiState(
            question = cached,
            pinned = cached?.userPinned ?: false,
            pinCount = cached?.pinCount ?: 0,
            // Answered anonymously here before? Then the next answer starts anonymous too (#4); a draft says itself.
            anonymous = kept?.anonymous ?: anonymousAnswers.contains(questionId),
            draft = kept?.text.orEmpty(),
            draftLink = kept?.link,
        )
    }

    init {
        load()
        viewModelScope.launch {
            for (userId in badgeQueue) {
                if (badgeLookups >= MAX_BADGE_LOOKUPS || !repository.userBadges.needsLookup(userId)) continue
                while (!RateGuard.allowBackground()) delay(BADGE_WAIT_MS)
                badgeLookups++
                attempt { repository.lookUpBadges(userId) }
                delay(BADGE_GAP_MS)
            }
        }
    }

    /** Pull to refresh (#8): the question and its answers straight from Stips, never the copy from a list. */
    fun refresh() {
        if (_state.value.refreshing) return
        // A fresh look reads everything: the "unread" bar goes (v0.13).
        _state.update { it.copy(unread = null) }
        load(fromList = false)
    }

    fun load() = load(fromList = true)

    private fun load(fromList: Boolean) {
        viewModelScope.launch {
            val started = System.nanoTime()
            _state.update { it.copy(loading = true, refreshing = !fromList, error = null, answersError = null) }
            // A copy from a list shown in the last 3 minutes saves a request (#5).
            val recent = if (fromList) repository.recentQuestion(questionId, RECENT_MS) else null
            val question = async { if (recent != null) Result.success(recent) else attempt { repository.question(questionId) } }
            val answers = async { attempt { repository.answers(questionId) } }
            val following = async { if (session.session.value.signedIn) attempt { repository.isFollowing(questionId) } else null }
            val q = question.await()
            val a = answers.await()
            val f = following.await()?.getOrNull()
            val elapsed = (System.nanoTime() - started) / 1_000_000
            if (q.isSuccess) repository.timings.record(Timings.QUESTION, elapsed)
            _state.update { s ->
                val loaded = q.getOrNull()
                val answers = a.getOrNull() ?: s.answers
                s.copy(
                    question = loaded ?: s.question,
                    pinned = loaded?.userPinned ?: s.pinned,
                    pinCount = loaded?.pinCount ?: s.pinCount,
                    following = f ?: s.following,
                    error = q.exceptionOrNull()?.asApiException(),
                    answers = answers,
                    answersError = a.exceptionOrNull()?.asApiException(),
                    loading = false,
                    refreshing = false,
                    loadedInMs = if (q.isSuccess) elapsed else s.loadedInMs,
                    anonymous = s.anonymous || (!anonymousTouched && answeredAnonymously(answers)),
                )
            }
            a.getOrNull()?.let { onAnswersLoaded(it) }
        }
    }

    fun togglePin() {
        val before = _state.value
        val pin = !before.pinned
        _state.update { it.copy(pinned = pin, pinCount = (it.pinCount + if (pin) 1 else -1).coerceAtLeast(0)) }
        viewModelScope.launch {
            try {
                repository.setPinned(questionId, pin)
                repository.updateCachedQuestion(questionId) { it.copy(userPinned = pin, pinCount = _state.value.pinCount) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(pinned = before.pinned, pinCount = before.pinCount, message = QuestionMessage.ActionFailed) }
            }
        }
    }

    /** Turns updates on or off; [announce] says so (Cancel turns them back without another message, v0.24). */
    fun toggleFollow(announce: Boolean = true) {
        val follow = _state.value.following != true
        val before = _state.value.following
        _state.update { it.copy(following = follow) }
        viewModelScope.launch {
            try {
                repository.setFollowing(questionId, follow)
                if (announce) _state.update { it.copy(message = if (follow) QuestionMessage.Following else QuestionMessage.NotFollowing) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(following = before, message = QuestionMessage.ActionFailed) }
            }
        }
    }

    fun setDraft(text: String) {
        _state.update {
            // Deleting a reply's carets by hand ends that reply, whichever of the two it was (v0.27).
            val replies = if (it.replies.isEmpty()) {
                it.replies
            } else {
                AnswerReplies.keptAfterEdit(it.replies, ReplyRefs.leadingCounts(it.draft), ReplyRefs.leadingCounts(text))
            }
            it.copy(draft = text, replies = replies, problem = null, postError = null)
        }
        if (ReplyRefs.leadingCount(text) == null) keptReplies = emptyList()
        saveDraft()
    }

    /**
     * Easy reply (v0.10): the draft opens with the carets pointing at [answer], counted in Stips' order from where this
     * answer will land (the bottom), or, while editing one (#56), from the edited answer's own place, so only to answers
     * above it; the pointers the replies wrote are replaced. Posting counts again, and corrects the answer afterwards
     * if others came in first.
     */
    fun replyTo(answer: Answer) = reply(answer, add = false)

    /** A held swipe (v0.27): [answer] is replied to as well, its pointer on the next line, up to two replies. */
    fun addReply(answer: Answer) = reply(answer, add = true)

    private fun reply(answer: Answer, add: Boolean) {
        val s = _state.value
        val editingId = s.editing?.id
        if (AnswerReplies.count(s.answers, answer.id, editingId) == null) return
        val replies = if (add && AnswerReplies.canAdd(s.replies, s.answers, answer.id, editingId)) s.replies + answer else listOf(answer)
        val counts = replies.map { AnswerReplies.count(s.answers, it.id, editingId) ?: return }
        keptReplies = emptyList()
        _state.update {
            it.copy(
                replies = replies,
                draft = ReplyRefs.withReplies(s.draft, counts, replaced = maxOf(1, s.replies.size)),
                draftVersion = it.draftVersion + 1,
                focusComposer = it.focusComposer + 1,
                problem = null,
                postError = null,
            )
        }
        saveDraft()
    }

    /** ✕ on a reply's bar: that reply goes, with its pointer, and any other stays (v0.27); without [answer], all go. */
    fun cancelReply(answer: Answer? = null) {
        val s = _state.value
        val editingId = s.editing?.id
        val left = if (answer == null) emptyList() else s.replies.filter { it.id != answer.id && AnswerReplies.count(s.answers, it.id, editingId) != null }
        val counts = left.mapNotNull { AnswerReplies.count(s.answers, it.id, editingId) }
        keptReplies = emptyList()
        _state.update {
            it.copy(
                replies = left,
                draft = ReplyRefs.withReplies(s.draft, counts, replaced = maxOf(1, s.replies.size)),
                draftVersion = it.draftVersion + 1,
            )
        }
        saveDraft()
    }

    fun setAnonymous(anonymous: Boolean) {
        anonymousTouched = true
        _state.update { it.copy(anonymous = anonymous) }
        saveDraft()
    }

    /** Stips marks the signed-in user's own answers, anonymous ones included. */
    private fun answeredAnonymously(answers: List<Answer>): Boolean = answers.any { it.isOwner && it.author.anonymous }

    fun setFollowOnAnswer(follow: Boolean) {
        _state.update { it.copy(followOnAnswer = follow) }
    }

    /** Attaches a link and names it with the page's title, as the site does. */
    fun attachLink(rawUrl: String) {
        val url = rawUrl.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
        _state.update { it.copy(draftLink = AnswerLink(url, null), linkLoading = true) }
        saveDraft()
        viewModelScope.launch {
            val title = repository.linkTitle(url)
            _state.update { s ->
                if (s.draftLink?.url == url) s.copy(draftLink = AnswerLink(url, title), linkLoading = false) else s
            }
            saveDraft()
        }
    }

    fun removeLink() {
        _state.update { it.copy(draftLink = null, linkLoading = false) }
        saveDraft()
    }

    fun startEdit(answer: Answer) {
        // The answer being written stays a draft, and comes back once the edit is done (v0.27).
        saveDraft()
        _state.update {
            it.copy(
                editing = answer,
                // The answers its opening pointers point at, if any: the reply bars show them, a swipe changes them (#56).
                replies = if (settings.settings.value.easyReply) AnswerReplies.repliedToAll(it.answers, answer) else emptyList(),
                draft = answer.text,
                draftVersion = it.draftVersion + 1,
                draftLink = answer.links.firstOrNull(),
                problem = null,
                postError = null,
            )
        }
    }

    fun cancelEdit() = restoreNewAnswer()

    /** Back from an edit (v0.27): the answer that was being written before it, from its draft, or an empty composer. */
    private fun restoreNewAnswer() {
        val draft = draftOwner()?.let { answerDrafts.get(it, questionId) }
        _state.update { s ->
            val ids = draft?.replyTo.orEmpty()
            val replies = ids.mapNotNull { id -> s.answers.firstOrNull { it.id == id } }.takeIf { it.size == ids.size }.orEmpty()
            s.copy(
                editing = null,
                replies = replies,
                draft = draft?.text.orEmpty(),
                draftVersion = s.draftVersion + 1,
                draftLink = draft?.link,
                anonymous = draft?.anonymous ?: s.anonymous,
                problem = null,
                postError = null,
            )
        }
    }

    /** Whose draft this is: the account the question was opened by, while it's still the one signed in (v0.27). */
    private fun draftOwner(): Long? = account?.takeIf { it == session.session.value.userId }

    /** The answer being written, kept for the next visit (v0.27); not an edit, whose text is the answer's own. */
    private fun saveDraft() {
        val owner = draftOwner() ?: return
        val s = _state.value
        if (s.editing != null) return
        answerDrafts.set(owner, questionId, AnswerDraft(s.draft, s.draftLink, s.anonymous, s.replies.map { it.id }.ifEmpty { keptReplies }))
    }

    /**
     * The kept draft's replies (v0.27), once the answers are in: when they're all still there and the draft still opens
     * with that many pointers, they're replies again, their carets counted anew (answers may have come since).
     */
    private fun restoreReplies(list: List<Answer>) {
        val ids = keptReplies
        if (ids.isEmpty()) return
        keptReplies = emptyList()
        val s = _state.value
        if (s.editing != null || s.replies.isNotEmpty()) return
        val targets = ids.mapNotNull { id -> list.firstOrNull { it.id == id } }
        if (targets.size != ids.size || ReplyRefs.leadingCounts(s.draft).size < ids.size) {
            saveDraft()
            return
        }
        val counts = targets.map { AnswerReplies.count(list, it.id) ?: return }
        _state.update { it.copy(replies = targets, draft = ReplyRefs.withReplies(it.draft, counts, replaced = counts.size), draftVersion = it.draftVersion + 1) }
        saveDraft()
    }

    fun post() {
        val current = _state.value
        if (current.posting) return
        val replies = current.replies
        val editing = current.editing
        // Emojis never reach Stips: it would cut the answer at the first one (#12).
        var text = EmojiFilter.strip(current.draft).trim()
        if (replies.isNotEmpty()) {
            // Counted again: a pull to refresh since the swipe may have brought answers in between. Pointers that are
            // still right stay as written ("^4" too).
            val counts = replies.map { AnswerReplies.count(current.answers, it.id, editing?.id) }
            if (counts.all { it != null }) {
                val right = counts.filterNotNull()
                if (ReplyRefs.leadingCounts(text).take(right.size) != right) text = ReplyRefs.withReplies(text, right, replaced = right.size)
            }
        }
        val problem = AnswerRules.check(text)
        if (problem != null) {
            _state.update { it.copy(problem = problem) }
            return
        }
        // On its way, a new answer is no draft any more (v0.27); it's kept again if posting fails.
        if (editing == null) draftOwner()?.let { answerDrafts.set(it, questionId, null) }
        viewModelScope.launch {
            _state.update { it.copy(posting = true, problem = null, postError = null) }
            // Leaving the question at once doesn't stop it: it's posted, or kept as the draft when posting fails.
            val posted = withContext(NonCancellable) { deliver(current, text, editing, replies) }
            if (posted) reloadAnswers()
        }
    }

    /** Posts or saves the answer; true when Stips took it. */
    private suspend fun deliver(current: QuestionUiState, text: String, editing: Answer?, replies: List<Answer>): Boolean = try {
        if (editing != null) {
            repository.editAnswer(editing.id, text, current.draftLink)
            // Whom it replies to now (#56), so a later correction keeps pointing there; without a reply, none.
            if (replies.isNotEmpty()) replyTargets.remember(editing.id, replies.map { it.id }) else replyTargets.forget(editing.id)
            _state.update { it.copy(posting = false, message = QuestionMessage.AnswerEdited) }
            // Back to the answer that was being written before the edit, if any (v0.27).
            restoreNewAnswer()
        } else {
            // Anonymous mode (#4) makes every answer anonymous while it's on.
            val anonymous = current.anonymous || settings.settings.value.anonymousModeOn()
            val newId = repository.postAnswer(questionId, text, anonymous, current.draftLink)
            if (newId != null && replies.isNotEmpty()) replyTargets.remember(newId, replies.map { it.id })
            if (anonymous) anonymousAnswers.remember(questionId)
            if (current.followOnAnswer) {
                attempt { repository.setFollowing(questionId, true) }.onSuccess { _state.update { s -> s.copy(following = true) } }
            }
            _state.update {
                it.copy(
                    posting = false,
                    draft = "",
                    draftVersion = it.draftVersion + 1,
                    draftLink = null,
                    replies = emptyList(),
                    // Answering reads the question, as writing back reads a chat.
                    unread = null,
                    message = QuestionMessage.AnswerPosted,
                )
            }
            saveDraft()
        }
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        _state.update { it.copy(posting = false, postError = e.asApiException()) }
        saveDraft()
        false
    }

    /**
     * Detaches the user's answer from their account. A named answer shows as anonymous from now on; an anonymous one
     * (#39) looks the same but isn't theirs any more: no editing, no "you" mark.
     */
    fun detach(answer: Answer) {
        viewModelScope.launch {
            try {
                repository.detachAnswer(answer.id)
                _state.update {
                    it.copy(message = if (answer.author.anonymous) QuestionMessage.AnswerUnlinked else QuestionMessage.AnswerDetached)
                }
                reloadAnswers()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = QuestionMessage.ActionFailed) }
            }
        }
    }

    /** Like the site: tapping your current vote again clears it. */
    fun vote(answer: Answer, direction: Int) {
        val newVote = if (answer.userVote == direction) 0 else direction
        val delta = newVote - answer.userVote
        updateAnswer(answer.id) {
            it.copy(userVote = newVote, score = it.score + delta, votesCount = VoteCounts.countAfter(it.votesCount, it.userVote, newVote))
        }
        viewModelScope.launch {
            try {
                repository.vote(answer.id, newVote)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateAnswer(answer.id) { it.copy(userVote = answer.userVote, score = answer.score, votesCount = answer.votesCount) }
                _state.update { it.copy(message = QuestionMessage.VoteFailed) }
            }
        }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    /** Sorts the answers for this visit (v0.16); leaving the question forgets it. */
    fun setSort(sort: AnswerSort) {
        _state.update { it.copy(sort = sort) }
    }

    /** Sends the user's words to Stips' moderators. */
    fun report(objType: String, id: Long, reason: String) {
        runAction(QuestionMessage.Reported) { repository.report(objType, id, reason) }
    }

    /**
     * Hides an item (and everything by [authorId] when given) on this phone at once. Its message offers *Undo* (#18);
     * [settleHide] runs when the message goes. A hide still waiting on an earlier message is kept and sent to Stips;
     * that message's *Undo* then takes back this one, the newest.
     */
    fun block(objType: String, id: Long, authorId: Long?) {
        pendingHide?.let { earlier -> repository.tellStipsHiddenLater(appScope, earlier.objType, earlier.id, earlier.authorId) }
        repository.blocks.block(objType, id, authorId)
        pendingHide = PendingHide(objType, id, authorId)
        _state.update { it.copy(message = QuestionMessage.Hidden) }
    }

    /** The hide's message is gone: [undo] brings the item back; otherwise Stips is told, as the site does. */
    fun settleHide(undo: Boolean) {
        // A message cut short (another screen opened, the phone turned) isn't shown again: its Undo would do nothing.
        _state.update { if (it.message == QuestionMessage.Hidden) it.copy(message = null) else it }
        val hide = pendingHide ?: return
        pendingHide = null
        if (undo) {
            repository.blocks.unblock(hide.objType, hide.id, hide.authorId)
        } else {
            repository.tellStipsHiddenLater(appScope, hide.objType, hide.id, hide.authorId)
        }
    }

    fun deleteAnswer(answer: Answer) {
        runAction(QuestionMessage.AnswerDeleted) {
            repository.deleteItem("ans", answer.id)
            _state.update { s -> s.copy(answers = s.answers.filterNot { it.id == answer.id }) }
            reloadAnswers()
        }
    }

    fun deleteQuestion() {
        viewModelScope.launch {
            try {
                repository.deleteItem("ask", questionId)
                _state.update { it.copy(closed = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = QuestionMessage.ActionFailed) }
            }
        }
    }

    /** Below Android 13, which confirms a copy by itself, the screen says the answer's text was copied (#38). */
    fun copied() {
        _state.update { it.copy(message = QuestionMessage.AnswerCopied) }
    }

    fun detachQuestion() {
        val anonymous = _state.value.question?.author?.anonymous == true
        runAction(if (anonymous) QuestionMessage.QuestionUnlinked else QuestionMessage.QuestionDetached) {
            repository.detachQuestion(questionId)
            attempt { repository.question(questionId) }.onSuccess { q -> _state.update { it.copy(question = q) } }
        }
    }

    fun editQuestion(title: String, body: String, link: String?) {
        val question = _state.value.question ?: return
        runAction(QuestionMessage.QuestionEdited) {
            repository.editQuestion(questionId, title.trim(), body.trim(), question.topics, link?.trim()?.takeIf { it.isNotEmpty() })
            attempt { repository.question(questionId) }.onSuccess { q -> _state.update { it.copy(question = q) } }
        }
    }

    /** The asker's flower for a good answer (Stips allows 5 per question). */
    fun sendFlower(answer: Answer) {
        _state.update { it.copy(flowering = it.flowering + answer.id) }
        viewModelScope.launch {
            try {
                repository.sendFlower(answer.id)
                updateAnswer(answer.id) { it.copy(flowered = true) }
                _state.update { it.copy(message = QuestionMessage.FlowerSent, flowering = it.flowering - answer.id) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = QuestionMessage.ActionFailed, flowering = it.flowering - answer.id) }
            }
        }
    }

    private fun runAction(success: QuestionMessage, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                _state.update { it.copy(message = success) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(message = QuestionMessage.ActionFailed) }
            }
        }
    }

    private suspend fun reloadAnswers() {
        attempt { repository.answers(questionId) }.onSuccess { list ->
            _state.update { s -> s.copy(answers = list, question = s.question?.copy(answerCount = list.size)) }
            onAnswersLoaded(list)
        }
    }

    /**
     * Stips sent the answers (in its order, oldest first): open where a notification pointed, remember what was shown
     * for the next one, and correct the user's easy replies if answers came in between (v0.10).
     */
    private suspend fun onAnswersLoaded(list: List<Answer>) {
        val focus = focusPending
        if (focus != null && list.isNotEmpty()) {
            val target = JumpRules.target(list, focus, seenBefore)
            if (target == null && focus == QuestionFocus.MyFlower && !ownershipRetried && session.session.value.signedIn) {
                // Opened cold from a phone notification: the answers may have come before the session, without
                // "this one's yours". Once more with the session.
                ownershipRetried = true
                viewModelScope.launch {
                    attempt { session.ensureSession() }
                    reloadAnswers()
                }
            } else {
                focusPending = null
                if (target != null) {
                    // New answers open under an "unread" bar; a flower lights up the answer that got it (v0.13).
                    val glow = focus == QuestionFocus.MyFlower
                    val unread = if (focus is QuestionFocus.NewAnswers) JumpRules.unread(list, target) else null
                    _state.update { it.copy(jump = target, jumpGlow = glow, unread = unread) }
                }
            }
        }
        list.maxOfOrNull { it.id }?.let { readMarks.markSeen(questionId, it) }
        restoreReplies(list)
        fixReplies(list)
    }

    /**
     * Easy reply (v0.10): the carets count the answers between the reply and its target, and answers posted while the
     * user wrote land in between (Stips orders by time). While Stips still lets the user edit, the opening pointers are
     * corrected, at most once per answer and visit, and only when the user's text still opens with as many as it had
     * replies (two since v0.27).
     */
    private suspend fun fixReplies(list: List<Answer>) {
        if (!settings.settings.value.easyReply) return
        list.forEachIndexed { index, answer ->
            if (!answer.isOwner || !answer.canEdit || answer.id in fixedReplies) return@forEachIndexed
            val targets = replyTargets.targets(answer.id)
            if (targets.isEmpty()) return@forEachIndexed
            val targetIndexes = targets.map { id -> list.indexOfFirst { it.id == id } }
            if (targetIndexes.any { it !in 0 until index }) return@forEachIndexed
            val written = ReplyRefs.leadingCounts(answer.text)
            if (written.size < targets.size) return@forEachIndexed
            val expected = targetIndexes.map { index - it }
            if (written.take(targets.size) == expected) return@forEachIndexed
            fixedReplies += answer.id
            val text = ReplyRefs.withReplies(answer.text, expected, replaced = targets.size)
            attempt { repository.editAnswer(answer.id, text, answer.links.firstOrNull()) }.onSuccess {
                updateAnswer(answer.id) { it.copy(text = text) }
                _state.update { it.copy(message = QuestionMessage.ReplyFixed) }
            }
        }
    }

    /** Authors of the answers on screen (v0.10): looked up in the background when their badges aren't known yet. */
    fun wantBadges(userIds: Collection<Long>) {
        for (id in userIds) {
            if (badgeAsked.add(id) && repository.userBadges.needsLookup(id)) badgeQueue.trySend(id)
        }
    }

    fun consumeJump() {
        _state.update { it.copy(jump = null) }
    }

    private fun updateAnswer(id: Long, change: (Answer) -> Answer) {
        _state.update { s -> s.copy(answers = s.answers.map { if (it.id == id) change(it) else it }) }
    }

    private companion object {
        const val RECENT_MS = 3 * 60_000L

        /** At most this many moderator lookups per visit; past it, only marks already known show (v0.10). */
        const val MAX_BADGE_LOOKUPS = 30
        const val BADGE_GAP_MS = 1_500L
        const val BADGE_WAIT_MS = 2_000L
    }

    private suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}

/** Pure rules for easy replies on answers (v0.10), also while editing one (#56). Answers are in Stips' order. */
object AnswerReplies {
    /**
     * How many answers up [targetId] is from the answer being written: a new one lands at the end, an edited one
     * ([editingId]) stays where it is. Null when the carets can't point there (they only point up) or either is gone.
     */
    fun count(answers: List<Answer>, targetId: Long, editingId: Long? = null): Int? {
        val target = answers.indexOfFirst { it.id == targetId }
        if (target < 0) return null
        val from = if (editingId == null) answers.size else answers.indexOfFirst { it.id == editingId }
        return ReplyRefs.countTo(target, from)
    }

    /** The answer [answer]'s opening pointer points at, or null when it doesn't open with one that does. */
    fun repliedTo(answers: List<Answer>, answer: Answer): Answer? = repliedToAll(answers, answer).firstOrNull()

    /** The most answers one easy reply answers at once (v0.27): a held swipe adds the second. */
    const val MAX_REPLIES = 2

    /**
     * The answers [answer]'s opening pointers point at (v0.27), in their order, up to [MAX_REPLIES]: as far as they
     * point at answers above it, so each one's place in the text is known.
     */
    fun repliedToAll(answers: List<Answer>, answer: Answer): List<Answer> {
        val index = answers.indexOfFirst { it.id == answer.id }
        if (index < 0) return emptyList()
        val found = ArrayList<Answer>()
        for (count in ReplyRefs.leadingCounts(answer.text)) {
            if (found.size >= MAX_REPLIES) break
            val target = ReplyRefs.target(index, count) ?: break
            found += answers[target]
        }
        return found
    }

    /**
     * Whether a held swipe can add [answerId] as another reply (v0.27): already replying to someone, to fewer than
     * [MAX_REPLIES], not to this one, and the carets can point at it.
     */
    fun canAdd(replies: List<Answer>, answers: List<Answer>, answerId: Long, editingId: Long? = null): Boolean =
        replies.isNotEmpty() && replies.size < MAX_REPLIES && replies.none { it.id == answerId } && count(answers, answerId, editingId) != null

    /**
     * The replies left after the draft was edited by hand (v0.27). [replies] go with the first of the opening pointers
     * the draft had ([before]), in order. When pointers went and the rest are still there in order, the replies whose
     * pointers went end, whichever they were; otherwise (a pointer typed over, say) as many stay as there are pointers
     * ([after]), the first ones, as with one reply. Pure.
     */
    fun <T> keptAfterEdit(replies: List<T>, before: List<Int>, after: List<Int>): List<T> {
        if (replies.isEmpty()) return replies
        if (after.size >= before.size) return if (replies.size > after.size) replies.take(after.size) else replies
        val stays = BooleanArray(before.size)
        var next = 0
        for (i in before.indices) {
            if (next < after.size && before[i] == after[next]) {
                stays[i] = true
                next++
            }
        }
        if (next < after.size) return replies.take(after.size)
        return replies.filterIndexed { i, _ -> i < stays.size && stays[i] }
    }
}
