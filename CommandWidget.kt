package com.commandcentre.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.commandcentre.app.Actions
import com.commandcentre.app.MainActivity
import com.commandcentre.app.R
import com.commandcentre.app.data.Store
import com.commandcentre.app.util.TimeUtil

/** Home-screen widget: open tasks, next item, focus minutes and one-tap capture buttons. */
class CommandWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        Store.init(context)
        val views = build(context)
        appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views) }
    }

    companion object {
        fun refresh(ctx: Context) {
            try {
                val mgr = AppWidgetManager.getInstance(ctx) ?: return
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, CommandWidget::class.java))
                if (ids.isEmpty()) return
                val views = build(ctx)
                ids.forEach { mgr.updateAppWidget(it, views) }
            } catch (e: Exception) {
                // Widget host unavailable – ignore.
            }
        }

        private fun build(ctx: Context): RemoteViews {
            val open = Store.tasks.value.filter { !it.done }
            val endToday = TimeUtil.endOfDay()
            val dueToday = open.count { it.due != null && it.due <= endToday }
            val next = open.sortedWith(compareBy<com.commandcentre.app.data.TaskItem>({ it.due ?: Long.MAX_VALUE }, { -it.priority })).firstOrNull()
            return RemoteViews(ctx.packageName, R.layout.widget_command).apply {
                setTextViewText(R.id.w_count, "${open.size} open · $dueToday due today")
                setTextViewText(
                    R.id.w_next,
                    next?.let { t -> "Next: ${t.title}" + (t.due?.let { " — " + TimeUtil.formatDue(it) } ?: "") }
                        ?: "All clear ✓"
                )
                setTextViewText(R.id.w_focus, "Focus today: ${Store.focusMinutesToday()} min")
                setOnClickPendingIntent(R.id.w_root, launch(ctx, Intent.ACTION_MAIN, 20))
                setOnClickPendingIntent(R.id.w_task, launch(ctx, Actions.NEW_TASK, 21))
                setOnClickPendingIntent(R.id.w_note, launch(ctx, Actions.NEW_NOTE, 22))
                setOnClickPendingIntent(R.id.w_voice, launch(ctx, Actions.VOICE_NOTE, 23))
                setOnClickPendingIntent(R.id.w_focus_btn, launch(ctx, Actions.FOCUS, 24))
            }
        }

        private fun launch(ctx: Context, action: String, code: Int): PendingIntent =
            PendingIntent.getActivity(
                ctx, code,
                Intent(ctx, MainActivity::class.java).setAction(action)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
