package dev.kyralabs.pingogram.feature.profile.ui

import dev.kyralabs.pingogram.core.domain.model.FormattedText
import dev.kyralabs.pingogram.core.domain.model.TextEntity
import dev.kyralabs.pingogram.core.domain.model.TextEntityType
import kotlinx.collections.immutable.toImmutableList

/**
 * Stage 8.7: a bio or description with plain `@username`s and links TDLib sent no entity for turned into mention
 * and URL entities, so they render as links and open who they name, like the entities TDLib does send. Parts an
 * existing entity already covers are left alone.
 */
internal fun FormattedText.withPlainBioLinks(): FormattedText {
    val covered = entities.map { it.offset until (it.offset + it.length) }
    fun free(start: Int, end: Int) = covered.none { start < it.last + 1 && it.first < end }
    val added = mutableListOf<TextEntity>()
    for (match in PLAIN_URL.findAll(text)) {
        val end = match.range.last + 1 - match.value.takeLastWhile { it in TRAILING_PUNCTUATION }.length
        if (end > match.range.first && free(match.range.first, end)) {
            added += TextEntity(match.range.first, end - match.range.first, TextEntityType.Url)
        }
    }
    for (match in PLAIN_MENTION.findAll(text)) {
        val start = match.range.first
        val end = match.range.last + 1
        if (free(start, end) && added.none { start < it.offset + it.length && it.offset < end }) {
            added += TextEntity(start, end - start, TextEntityType.Mention)
        }
    }
    if (added.isEmpty()) return this
    return copy(entities = (entities + added).sortedBy { it.offset }.toImmutableList())
}

/** A plain link in a bio: a scheme, `www.`, or a `t.me` name. */
private val PLAIN_URL = Regex("""(?:https?://|www\.|t\.me/)[^\s]+""", RegexOption.IGNORE_CASE)

/** A plain `@username` in a bio, not the tail of an email address or another name. */
private val PLAIN_MENTION = Regex("""(?<![A-Za-z0-9_@])@[A-Za-z][A-Za-z0-9_]{3,31}""")

/** Sentence punctuation a plain link does not end with. */
private const val TRAILING_PUNCTUATION = ".,;:!?，。；：！？、)）]】>》\"'”’"
