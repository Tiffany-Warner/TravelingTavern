package com.tiffles.travelingtavern.domain.model.memorybooks

/**
 * One round of summaries (Arcs, Chapters …) Memory Books made from memories and shows for review.
 * [tier] is their kind as Memory Books writes it ("Arc"); [kind] the same, null when the app doesn't
 * know it. [choices]: each summary can be kept or written again; false when Memory Books can't tell which memories belong to which summary, so only
 * the whole round can be saved. [saved]: how many summaries earlier rounds saved. [leftOver]: how many
 * memories none of these summaries took; Memory Books asks the model about them after a save.
 */
data class SummaryPreview(
    override val id: Long,
    val tier: String,
    val kind: SummaryKind?,
    val choices: Boolean,
    val saved: Int,
    val leftOver: Int,
    val cards: List<SummaryCard>,
    override val chat: MemoryChat
) : PendingReview

/** One summary of a round: Memory Books' own [index] for it, its text, and the titles of the memories it was made from. */
data class SummaryCard(
    val index: Int,
    val title: String,
    val content: String,
    val keywords: List<String>,
    val keep: Boolean,
    val sources: List<String>
)

/** What Review summaries hands back to Memory Books. */
sealed interface SummaryPreviewAnswer {
    /**
     * Memory Books' Finish Review and Save with every card as edited: the kept ones are saved. It
     * then asks the model again for those not kept, for memories left over and for missing keywords.
     */
    data class Save(val cards: List<EditedSummary>) : SummaryPreviewAnswer

    /** Regenerate Batch: nothing of this round is saved, and the model writes all of it again. */
    data object TryAgain : SummaryPreviewAnswer

    /** Cancel: nothing of this round is saved. */
    data object Discard : SummaryPreviewAnswer
}

/** Card [index] as the user leaves it. [keep] false: write it again from the same memories. */
data class EditedSummary(val index: Int, val title: String, val content: String, val keywords: List<String>, val keep: Boolean) {
    /** Never prints what the user typed: lengths only. */
    override fun toString() = "EditedSummary(index=$index, title=${title.length}, content=${content.length}, keywords=${keywords.size}, keep=$keep)"
}
