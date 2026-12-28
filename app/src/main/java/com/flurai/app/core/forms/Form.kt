package com.flurai.app.core.forms

enum class FormGroup(val title: String) { Basic("Basic"), Middle("Middle"), Advanced("Advanced") }

/**
 * A form a word can be put in. Several can be stacked (want to + negative + past = 食べたくなかった).
 * [id] is stored in learners' progress, their settings and content.db (tools/content/forms.py): never change one.
 * [label] names the form without giving its ending away, because it is the question.
 */
enum class Form(val id: String, val label: String, val group: FormGroup) {
    Polite("polite", "Polite", FormGroup.Basic),
    Negative("negative", "Negative", FormGroup.Basic),
    Past("past", "Past", FormGroup.Basic),
    Te("te", "て-form", FormGroup.Basic),
    Want("want", "Want to", FormGroup.Middle),
    Potential("potential", "Can do", FormGroup.Middle),
    Volitional("volitional", "Let's", FormGroup.Middle),
    Tara("tara", "If / when (たら)", FormGroup.Middle),
    Ba("ba", "If (ば)", FormGroup.Middle),
    Ongoing("ongoing", "Ongoing (is doing)", FormGroup.Middle),
    Passive("passive", "Passive (is done)", FormGroup.Advanced),
    Causative("causative", "Causative (make or let do)", FormGroup.Advanced),
    CausativePassive("causative_passive", "Causative passive (is made to do)", FormGroup.Advanced),
    Command("command", "Command", FormGroup.Advanced),
    ;

    companion object {
        /** The most forms stacked in one answer. */
        const val MAX_STACKED = 3

        val Basic: Set<Form> = entries.filter { it.group == FormGroup.Basic }.toSet()

        fun ofId(id: String): Form? = entries.firstOrNull { it.id == id }

        /** "negative,past" as a set; ids this version does not know are left out. */
        fun decode(text: String): Set<Form> = text.split(',').mapNotNull { ofId(it.trim()) }.toSet()

        fun encode(forms: Set<Form>): String = entries.filter { it in forms }.joinToString(",") { it.id }
    }
}
