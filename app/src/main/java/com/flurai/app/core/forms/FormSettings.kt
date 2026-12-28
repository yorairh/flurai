package com.flurai.app.core.forms

/** Which exercises a round holds. */
enum class FormMode(val id: String, val label: String) { Both("both", "Both"), Words("words", "Words only"), Sentences("sentences", "Sentences only") }

/** What the learner practices. [jlpt] is the hardest level asked about, null for their own level. */
data class FormSettings(
    val jlpt: Int? = null,
    val kinds: Set<WordKind> = WordKind.entries.toSet(),
    val forms: Set<Form> = Form.Basic,
    /** Several forms in one answer. */
    val combine: Boolean = true,
    val mode: FormMode = FormMode.Both,
    val count: Int = 10,
) {
    /** The stored form (a setting, also in the backup): names here never change. */
    fun encode(): String = listOf(
        "level=${jlpt ?: ""}", "kinds=${WordKind.entries.filter { it in kinds }.joinToString(",") { it.id }}", "forms=${Form.encode(forms)}",
        "combine=${if (combine) 1 else 0}", "mode=${mode.id}", "count=$count",
    ).joinToString(";")

    companion object {
        val Counts = listOf(10, 20, 30)

        /** Anything missing or unreadable takes its default. */
        fun decode(text: String?): FormSettings {
            val d = FormSettings()
            val values = text.orEmpty().split(';').mapNotNull { part -> part.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            return FormSettings(
                jlpt = values["level"]?.toIntOrNull()?.takeIf { it in 1..5 },
                kinds = values["kinds"]?.split(',')?.mapNotNull { WordKind.ofId(it) }?.toSet()?.takeIf { it.isNotEmpty() } ?: d.kinds,
                forms = values["forms"]?.let { Form.decode(it) }?.takeIf { it.isNotEmpty() } ?: d.forms,
                combine = values["combine"]?.let { it == "1" } ?: d.combine,
                mode = FormMode.entries.firstOrNull { it.id == values["mode"] } ?: d.mode,
                count = values["count"]?.toIntOrNull()?.takeIf { it in Counts } ?: d.count,
            )
        }
    }
}
