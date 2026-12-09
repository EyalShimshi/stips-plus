package io.github.eyalshimshi.betterstips.util

import io.github.eyalshimshi.betterstips.data.model.AnswerLink
import io.github.eyalshimshi.betterstips.data.model.AnswerRevision
import io.github.eyalshimshi.betterstips.data.model.Question
import io.github.eyalshimshi.betterstips.data.model.QuestionRevision
import java.time.Instant

/**
 * An answer's or a question's (v0.27) versions from Stips' revisions, newest first, as the site's "גרסאות קודמות" shows
 * them (v0.13, #10). Pure.
 */
object EditHistory {
    enum class Editor { Owner, Moderator, Stips, Unknown }

    data class Version(
        val text: String,
        val links: List<AnswerLink>,
        /** Who made the edit that produced this version; null for the original. */
        val editedBy: Editor?,
        val editedAt: Instant?,
        val editedAtText: String?,
        val current: Boolean,
    ) {
        val original: Boolean get() = editedBy == null
    }

    /** Stips' `editor`: "owner" (the one who answered), "moderator", or "platformAdmin" (Stips itself). */
    fun editor(value: String?): Editor = when (value?.trim()?.lowercase()) {
        "owner" -> Editor.Owner
        "moderator" -> Editor.Moderator
        "platformadmin" -> Editor.Stips
        else -> Editor.Unknown
    }

    /**
     * The versions, newest first: the current one, then each revision's. A revision keeps what its edit changed as it
     * was before; the rest shows as it is now, as on the site. The newest revision's edit made the current version, the
     * next one's made the version before it, and so on; the oldest version is the original.
     */
    fun versions(currentText: String, currentLinks: List<AnswerLink>, revisions: List<AnswerRevision>): List<Version> {
        val result = ArrayList<Version>(revisions.size + 1)
        result += version(currentText, currentLinks, revisions.getOrNull(0), current = true)
        revisions.forEachIndexed { i, revision ->
            result += version(revision.text ?: currentText, revision.links ?: currentLinks, revisions.getOrNull(i + 1), current = false)
        }
        return result
    }

    private fun version(text: String, links: List<AnswerLink>, madeBy: AnswerRevision?, current: Boolean) = Version(
        text = text,
        links = links,
        editedBy = madeBy?.let { editor(it.editor) },
        editedAt = madeBy?.time,
        editedAtText = madeBy?.timeText,
        current = current,
    )

    /** One version of a question (v0.27): its title, words, topics and attached link, and the edit that made it. */
    data class QuestionVersion(
        val title: String,
        val body: String,
        val topics: List<String>,
        val link: String?,
        /** Who made the edit that produced this version; null for the original. */
        val editedBy: Editor?,
        val editedAt: Instant?,
        val editedAtText: String?,
        val current: Boolean,
    ) {
        val original: Boolean get() = editedBy == null
    }

    /**
     * A question's versions, newest first (v0.27), as answers' are: the current one, then each revision's. A revision
     * keeps the whole question before its edit; a field it doesn't have is taken from the version after it.
     */
    fun questionVersions(current: Question, revisions: List<QuestionRevision>): List<QuestionVersion> {
        val result = ArrayList<QuestionVersion>(revisions.size + 1)
        var newer = QuestionVersion(
            title = current.title,
            body = current.body,
            topics = current.topics,
            link = current.link,
            editedBy = revisions.firstOrNull()?.let { editor(it.editor) },
            editedAt = revisions.firstOrNull()?.time,
            editedAtText = revisions.firstOrNull()?.timeText,
            current = true,
        )
        result += newer
        revisions.forEachIndexed { i, revision ->
            val madeBy = revisions.getOrNull(i + 1)
            newer = QuestionVersion(
                title = revision.title ?: newer.title,
                body = revision.body ?: newer.body,
                topics = revision.topics ?: newer.topics,
                link = when (val old = revision.link) {
                    null -> newer.link
                    else -> old.ifBlank { null }
                },
                editedBy = madeBy?.let { editor(it.editor) },
                editedAt = madeBy?.time,
                editedAtText = madeBy?.timeText,
                current = false,
            )
            result += newer
        }
        return result
    }
}
