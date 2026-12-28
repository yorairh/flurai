package com.flurai.app.core.forms

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormGuidesTest {
    @Test
    fun everyFormHasAPageWhoseExamplesExist() {
        for (form in Form.entries) {
            val guide = formGuide(form)
            assertEquals(form, guide.form)
            assertTrue(guide.rules.isNotEmpty())
            guide.rules.forEach { rule ->
                assertTrue(rule.examples.isNotEmpty())
                rule.examples.forEach { assertTrue("$form ${it.written}", Conjugator.variants(it, setOf(form)).isNotEmpty()) }
            }
        }
    }

    @Test
    fun theLinksOpenRealLessonsAndPoints() {
        BundledSQLiteDriver().open("src/main/assets/content.db", SQLITE_OPEN_READONLY).use { db ->
            fun ids(table: String) = db.prepare("SELECT id FROM $table").use { r -> buildSet { while (r.step()) add(r.getInt(0)) } }
            val lessons = ids("course_lesson")
            val points = ids("grammar_point")
            Form.entries.map(::formGuide).forEach {
                assertTrue("${it.form}", lessons.containsAll(it.lessons) && it.lessons.isNotEmpty())
                assertTrue("${it.form}", points.containsAll(it.points) && it.points.isNotEmpty())
            }
        }
    }

    @Test
    fun theTableOfAWordListsOnlyFormsPeopleUse() {
        val eat = formTable(taberu).toMap()
        assertEquals("食べませんでした", eat.getValue(setOf(Form.Polite, Form.Negative, Form.Past)).written)
        assertEquals(18, eat.size)
        assertTrue(formTable(aru).none { Form.Passive in it.first || Form.Want in it.first })
        assertEquals("高ければ", formTable(takai).toMap().getValue(setOf(Form.Ba)).written)
    }
}
