package com.example.sprach_tagebuch

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Knopf für den Startbildschirm des Handys, der sofort ein neues Diktat beginnt. */
class DictateWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { manager.updateAppWidget(it, views(context)) }
    }

    companion object {
        /** Nach einem Wechsel der App-Sprache muss auch das Widget neu beschriftet werden. */
        fun refresh(context: Context) {
            AppWidgetManager.getInstance(context)
                ?.updateAppWidget(ComponentName(context, DictateWidget::class.java), views(context))
        }

        private fun views(context: Context): RemoteViews {
            val texts = (context.applicationContext as DiaryApp).settings.localized(context)
            val dictate = PendingIntent.getActivity(
                context,
                1,
                Intent(context, MainActivity::class.java)
                    .setAction(MainActivity.ACTION_DICTATE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return RemoteViews(context.packageName, R.layout.widget_dictate).apply {
                setTextViewText(R.id.label, texts.getString(R.string.speak))
                setOnClickPendingIntent(R.id.button, dictate)
            }
        }
    }
}
