package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.LiveStreamApp
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Restores interrupted background recordings after device reboot or app update.
 * On Android 15+ (API 35+), dataSync foreground services cannot be launched directly from
 * BOOT_COMPLETED, so we post a one-tap notification to let the user resume safely.
 */
class RecordingBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext as? LiveStreamApp ?: return@launch
                val pending = app.container.recordingRepository.getPendingAutoResume()
                if (pending.isEmpty()) return@launch

                if (Build.VERSION.SDK_INT >= 35) {
                    postResumePromptNotification(context, pending.size)
                } else {
                    try {
                        StreamRecordService.resumePending(context)
                    } catch (_: Exception) {
                        postResumePromptNotification(context, pending.size)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postResumePromptNotification(context: Context, count: Int) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                StreamRecordService.CHANNEL_DONE,
                context.getString(R.string.recordings_notification_done_channel),
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_AUTO_RESUME_RECORDINGS, true)
        }
        val pi = PendingIntent.getActivity(
            context,
            301,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, StreamRecordService.CHANNEL_DONE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("检测到 $count 个未完成的直播录制")
            .setContentText("点击立即恢复后台录制，继续保存直到直播结束")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        nm.notify(4200, notification)
    }
}
