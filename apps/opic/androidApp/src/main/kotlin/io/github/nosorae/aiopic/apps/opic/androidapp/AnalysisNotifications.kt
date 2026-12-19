package io.github.nosorae.aiopic.apps.opic.androidapp

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import io.github.nosorae.aiopic.apps.opic.shared.ProgressNotice

/**
 * 대화 정리 진행 알림(#229, F25.1). 소리 없이 알림창에만 둔다.
 * 알림 권한을 거절했으면 시스템이 띄우지 않을 뿐 정리는 그대로 돈다.
 */
internal object AnalysisNotifications {
    private const val PROGRESS = "analysis_progress"

    fun createChannels(context: Context) = context.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(PROGRESS, "대화 정리", NotificationManager.IMPORTANCE_LOW))

    fun progress(context: Context, progress: ProgressNotice): Notification = Notification.Builder(context, PROGRESS)
        .setSmallIcon(android.R.drawable.stat_sys_upload)
        .setContentTitle(progress.title)
        .setContentText(progress.text)
        .setProgress(progress.total, progress.done, false)
        .setContentIntent(open(context))
        .setOngoing(true)
        .build()

    /** 진행 알림을 누르면 앱을 앞으로 가져온다. */
    private fun open(context: Context): PendingIntent = PendingIntent.getActivity(context, 0, context.packageManager.getLaunchIntentForPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}
