package com.example.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.R
import com.example.data.StreamProtocol
import com.example.data.local.StreamEntity

object ExternalPlayerLauncher {

    fun launchExternalPlayer(context: Context, stream: StreamEntity): Boolean {
        return try {
            val uri = Uri.parse(stream.url)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                when (stream.protocolEnum) {
                    StreamProtocol.HLS -> setDataAndType(uri, "application/x-mpegURL")
                    StreamProtocol.FLV -> setDataAndType(uri, "video/x-flv")
                    StreamProtocol.RTMP, StreamProtocol.RTMPS -> data = uri
                    StreamProtocol.OTHER -> setDataAndType(uri, "video/*")
                }
                putExtra("title", stream.name)
                if (stream.userAgent.isNotBlank()) {
                    putExtra("headers", arrayOf("User-Agent", stream.userAgent))
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(
                intent,
                context.getString(R.string.chooser_external_player)
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            true
        } catch (_: Exception) {
            // Fallback without MIME type for players that match scheme only
            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(stream.url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val chooser = Intent.createChooser(
                    fallbackIntent,
                    context.getString(R.string.chooser_external_player)
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    fun shareStream(context: Context, stream: StreamEntity) {
        val shareText = "${stream.name}\n${stream.url}"
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, stream.name)
            putExtra(Intent.EXTRA_TEXT, shareText)
        }
        val chooser = Intent.createChooser(
            sendIntent,
            context.getString(R.string.chooser_share_stream)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun readClipboardText(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }
}
