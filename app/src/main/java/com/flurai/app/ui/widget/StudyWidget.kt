package com.flurai.app.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.flurai.app.AppLink
import com.flurai.app.FluRaiApp
import com.flurai.app.IncomingLink
import com.flurai.app.MainActivity
import com.flurai.app.R
import com.flurai.app.core.activity.SettingsRepository
import com.flurai.app.core.activity.StreakStats
import com.flurai.app.core.activity.StudyActivityRepository
import com.flurai.app.core.activity.computeStreaks
import com.flurai.app.core.activity.studyEpochDay
import com.flurai.app.core.auth.AuthRepository
import com.flurai.app.core.auth.uid
import com.flurai.app.core.profile.StudyProfileRepository
import com.flurai.app.core.study.StudyRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant

/** The words on the widget. [toStudy]: there are cards for today, so tapping them starts studying. */
data class WidgetText(
    val streak: String,
    val streakLabel: String,
    val reviews: String,
    val newWords: String,
    val toStudy: Boolean,
    /** What a screen reader says for the whole widget. */
    val description: String,
)

/** The same numbers as Home: cards to review today and new words left. The check mark: today already counts. */
fun widgetText(streak: StreakStats, reviews: Int, newWords: Int): WidgetText {
    val days = if (streak.current == 1) "1 day" else "${streak.current} days"
    return WidgetText(
        streak = "${streak.current}",
        streakLabel = if (streak.todayMet) "day streak ✓" else "day streak",
        reviews = "$reviews",
        newWords = "$newWords",
        toStudy = reviews + newWords > 0,
        description = "FluRai. Streak: $days${if (streak.todayMet) ", today counts" else ""}. Today: $reviews to review, $newWords new.",
    )
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetDependencies {
    fun auth(): AuthRepository
    fun profiles(): StudyProfileRepository
    fun settings(): SettingsRepository
    fun activity(): StudyActivityRepository
    fun studyRepository(): StudyRepository
}

/**
 * The home screen widget: the streak and today's cards. The phone asks for an update about once an hour (which
 * also catches the 4 a.m. start of a new study day); the app updates it whenever it is left ([refresh]).
 */
class StudyWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        (context.applicationContext as FluRaiApp).appScope.launch {
            try { refresh(context) } finally { pending.finish() }
        }
    }

    companion object {
        /** Redraws every FluRai widget on the home screen; does nothing when there is none. */
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val widget = ComponentName(context, StudyWidget::class.java)
            if (manager.getAppWidgetIds(widget).isEmpty()) return
            runCatching { manager.updateAppWidget(widget, draw(context, load(context))) }
                .onFailure { Log.w("StudyWidget", "could not update the widget", it) }
        }

        /** Null when nobody is signed in or the first setup is not done. */
        private suspend fun load(context: Context): WidgetText? {
            val deps = EntryPointAccessors.fromApplication(context.applicationContext, WidgetDependencies::class.java)
            val uid = deps.auth().uid ?: return null
            val profile = deps.profiles().profile(uid).first() ?: return null
            val days = deps.activity().all(uid).associate { it.day to it.seconds }
            val streak = computeStreaks(days, studyEpochDay(Instant.now()), deps.settings().settings(uid).first().streakMinutes * 60)
            val study = deps.studyRepository()
            return widgetText(
                streak,
                reviews = study.dueCount(uid).first(),
                newWords = study.planLeftToday(uid, profile).first() + study.unstartedCount(uid).first(),
            )
        }

        private fun draw(context: Context, text: WidgetText?): RemoteViews = RemoteViews(context.packageName, R.layout.widget_study).apply {
            val ready = text != null
            setViewVisibility(R.id.widget_numbers, if (ready) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.widget_message, if (ready) View.GONE else View.VISIBLE)
            val open = Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setOnClickPendingIntent(R.id.widget_root, pending(context, 0, open))
            if (text == null) {
                setContentDescription(R.id.widget_root, context.getString(R.string.widget_not_ready))
                return@apply
            }
            setContentDescription(R.id.widget_root, text.description)
            setTextViewText(R.id.widget_streak, text.streak)
            setTextViewText(R.id.widget_streak_label, text.streakLabel)
            setTextViewText(R.id.widget_reviews, text.reviews)
            setTextViewText(R.id.widget_new, text.newWords)
            setOnClickPendingIntent(R.id.widget_today, pending(context, 1, if (text.toStudy) IncomingLink.intent(context, AppLink.Study) else open))
        }

        private fun pending(context: Context, code: Int, intent: Intent): PendingIntent =
            PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
