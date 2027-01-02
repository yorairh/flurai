package com.flurai.app.core.forms

/**
 * The sentences and words Word forms asked about last, oldest first, so that the next rounds ask about others.
 * It stays on the phone (not in the backup): losing it only means that something may be asked again sooner.
 */
data class RecentQuestions(val sentences: List<Int> = emptyList(), val words: List<Int> = emptyList()) {

    operator fun plus(question: FormQuestion) = RecentQuestions(
        sentences = question.sentence?.let { sentences.with(it.id) } ?: sentences,
        words = words.with(question.word.id),
    )

    fun encode(): String = sentences.joinToString(",") + ";" + words.joinToString(",")

    private fun List<Int>.with(id: Int) = (this - id + id).takeLast(KEPT)

    companion object {
        const val KEPT = 300

        fun decode(text: String?): RecentQuestions {
            val (sentences, words) = (text.orEmpty().split(';') + listOf("", "")).map { part -> part.split(',').mapNotNull { it.toIntOrNull() } }
            return RecentQuestions(sentences, words)
        }
    }
}
