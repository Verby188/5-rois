package com.verby188.admobwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews

class RevenueWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Ne pas lancer refreshNow ici : WorkManager peut lui-même provoquer un onUpdate,
        // ce qui bouclerait. schedule() est sans effet si la tâche existe déjà.
        RefreshWorker.schedule(context)
        render(context)
    }

    override fun onDisabled(context: Context) = RefreshWorker.cancel(context)

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            render(context, context.getString(R.string.status_refreshing))
            RefreshWorker.refreshNow(context)
        }
    }

    companion object {
        private const val ACTION_REFRESH = "com.verby188.admobwidget.REFRESH"

        fun render(context: Context, status: String? = null) {
            val store = Store(context)
            val views = RemoteViews(context.packageName, R.layout.widget).apply {
                setTextViewText(R.id.today, store.today)
                setTextViewText(R.id.yesterday, store.yesterday)
                setTextViewText(R.id.month, store.month)
                setTextViewText(R.id.status, status ?: store.status)
                val week = store.week
                // Un message d'erreur a besoin de la place du graphique.
                val showChart = week.isNotEmpty() && !store.hasError
                setViewVisibility(R.id.chart, if (showChart) View.VISIBLE else View.GONE)
                if (showChart) {
                    setImageViewBitmap(
                        R.id.chart_past, WeekChart.draw(context, week) { it < week.lastIndex }
                    )
                    setImageViewBitmap(
                        R.id.chart_today, WeekChart.draw(context, week) { it == week.lastIndex }
                    )
                }
                setOnClickPendingIntent(
                    R.id.root,
                    PendingIntent.getActivity(
                        context, 0, Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_IMMUTABLE
                    )
                )
                setOnClickPendingIntent(
                    R.id.refresh,
                    PendingIntent.getBroadcast(
                        context, 0,
                        Intent(context, RevenueWidget::class.java).setAction(ACTION_REFRESH),
                        PendingIntent.FLAG_IMMUTABLE
                    )
                )
            }
            AppWidgetManager.getInstance(context)
                .updateAppWidget(ComponentName(context, RevenueWidget::class.java), views)
        }
    }
}
