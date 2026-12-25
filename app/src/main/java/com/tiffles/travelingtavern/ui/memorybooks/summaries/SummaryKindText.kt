package com.tiffles.travelingtavern.ui.memorybooks.summaries

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import com.tiffles.travelingtavern.R
import com.tiffles.travelingtavern.domain.model.memorybooks.SummaryKind

/** "Arc", "Chapter" … */
@StringRes
internal fun SummaryKind.nameRes(): Int = when (this) {
    SummaryKind.Arc -> R.string.memories_tier_arc
    SummaryKind.Chapter -> R.string.memories_tier_chapter
    SummaryKind.Book -> R.string.memories_tier_book
    SummaryKind.Legend -> R.string.memories_tier_legend
    SummaryKind.Series -> R.string.memories_tier_series
    SummaryKind.Epic -> R.string.memories_tier_epic
}

/** "An Arc", "A Chapter" … */
@StringRes
internal fun SummaryKind.withArticleRes(): Int = when (this) {
    SummaryKind.Arc -> R.string.make_summary_a_arc
    SummaryKind.Chapter -> R.string.make_summary_a_chapter
    SummaryKind.Book -> R.string.make_summary_a_book
    SummaryKind.Legend -> R.string.make_summary_a_legend
    SummaryKind.Series -> R.string.make_summary_a_series
    SummaryKind.Epic -> R.string.make_summary_a_epic
}

/** "Make an Arc", "Make a Chapter" … */
@StringRes
internal fun SummaryKind.makeRes(): Int = when (this) {
    SummaryKind.Arc -> R.string.make_summary_make_arc
    SummaryKind.Chapter -> R.string.make_summary_make_chapter
    SummaryKind.Book -> R.string.make_summary_make_book
    SummaryKind.Legend -> R.string.make_summary_make_legend
    SummaryKind.Series -> R.string.make_summary_make_series
    SummaryKind.Epic -> R.string.make_summary_make_epic
}

/** The word for [count] entries of this kind: "Arc" / "Arcs"; null: "memory" / "memories". */
@Composable
internal fun SummaryKind?.noun(count: Int): String = pluralStringResource(nounRes(), count)

/** The word for several entries of this kind: "Arcs", "memories". */
@Composable
internal fun SummaryKind?.manyNoun(): String = noun(SEVERAL)

/**
 * The word for [count] of the entries a summary of this kind is made from: "memories" for an Arc, "Arcs"
 * for a Chapter; "entries" when the kind isn't known.
 */
@Composable
internal fun SummaryKind?.sourceNoun(count: Int): String =
    if (this == null) pluralStringResource(R.plurals.summary_review_entries, count) else source.noun(count)

/** The word for several of them. */
@Composable
internal fun SummaryKind?.manySourcesNoun(): String = sourceNoun(SEVERAL)

@PluralsRes
private fun SummaryKind?.nounRes(): Int = when (this) {
    null -> R.plurals.make_summary_memories
    SummaryKind.Arc -> R.plurals.make_summary_arcs
    SummaryKind.Chapter -> R.plurals.make_summary_chapters
    SummaryKind.Book -> R.plurals.make_summary_books
    SummaryKind.Legend -> R.plurals.make_summary_legends
    SummaryKind.Series -> R.plurals.make_summary_series
    SummaryKind.Epic -> R.plurals.make_summary_epics
}

private const val SEVERAL = 2
