package com.fitcast.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.fitcast.app.FitCastApplication
import com.fitcast.app.MainActivity
import com.fitcast.app.R
import com.fitcast.app.scanner.BitmapUtils
import kotlin.math.min

/**
 * Full-bleed portrait home screen widget displaying today's AI-generated outfit photo on the user,
 * a translucent weather temperature badge, editorial outfit title, and one-tap refresh button.
 */
class FitCastWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { widgetId ->
            updateWidget(context, appWidgetManager, widgetId, isRefreshing = false)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_LOOK) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, FitCastWidgetProvider::class.java))
            ids.forEach { updateWidget(context, mgr, it, isRefreshing = true) }

            val request = OneTimeWorkRequestBuilder<DailyOutfitWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "fitcast_widget_refresh",
                ExistingWorkPolicy.REPLACE,
                request
            )
        }
    }

    companion object {
        const val ACTION_REFRESH_LOOK = "com.fitcast.app.ACTION_REFRESH_LOOK"

        fun updateAllWidgets(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, FitCastWidgetProvider::class.java))
            ids.forEach { updateWidget(context, mgr, it, isRefreshing = false) }
        }

        private fun updateWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int,
            isRefreshing: Boolean
        ) {
            val app = context.applicationContext as? FitCastApplication
            val repo = app?.repository
            val settings = repo?.getSettingsSnapshot()
            val look = repo?.getCurrentDailyLookSync()
            val weather = look?.weatherSnapshot ?: repo?.getCurrentWeatherSync()

            val views = RemoteViews(context.packageName, R.layout.widget_fitcast)

            // Launch FitCast main screen on widget tap
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                appWidgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPending)

            // Trigger immediate WorkManager refresh on refresh button tap
            val refreshIntent = Intent(context, FitCastWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_LOOK
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                991,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)

            // Populate weather badge
            if (weather != null && settings != null) {
                views.setTextViewText(R.id.widget_temp_text, weather.formatTemp(settings.tempUnit))
                views.setTextViewText(R.id.widget_condition_text, weather.conditionLabel)
            }

            // Populate outfit title, badge & subtitle
            if (isRefreshing) {
                views.setTextViewText(R.id.widget_badge_text, "FITCAST • STYLING…")
                views.setTextViewText(R.id.widget_subtitle_text, context.getString(R.string.widget_loading))
            } else if (look != null) {
                val badge = "${look.renderModeLabel.uppercase()} • ${look.matchScore}% MATCH"
                views.setTextViewText(R.id.widget_badge_text, badge)
                views.setTextViewText(R.id.widget_title_text, look.title)
                views.setTextViewText(R.id.widget_subtitle_text, look.summary)
            } else {
                views.setTextViewText(R.id.widget_badge_text, "FITCAST • TODAY")
                views.setTextViewText(R.id.widget_title_text, context.getString(R.string.widget_default_title))
                views.setTextViewText(R.id.widget_subtitle_text, "Open FitCast to create your look")
            }

            // Load portrait bitmap scaled safely under Binder transaction limit (~1MB)
            val imgPath = look?.renderedImagePath
            if (imgPath != null) {
                val raw = BitmapUtils.loadBitmap(context, imgPath, maxDimension = 760)
                if (raw != null) {
                    val safe = ensureBinderSafeBitmap(raw)
                    views.setImageViewBitmap(R.id.widget_outfit_image, safe)
                }
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }

        private fun ensureBinderSafeBitmap(src: Bitmap): Bitmap {
            val maxDim = 680
            val scale = min(1f, maxDim.toFloat() / maxOf(src.width, src.height).toFloat())
            return if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    src,
                    (src.width * scale).toInt().coerceAtLeast(1),
                    (src.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            } else src
        }

        fun requestPinWidget(context: Context): Boolean {
            val mgr = AppWidgetManager.getInstance(context)
            if (!mgr.isRequestPinAppWidgetSupported) return false
            val provider = ComponentName(context, FitCastWidgetProvider::class.java)
            return mgr.requestPinAppWidget(provider, null, null)
        }
    }
}
