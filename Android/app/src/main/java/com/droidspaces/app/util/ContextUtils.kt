package com.droidspaces.app.util

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.droidspaces.app.R

/** No browser at all on a locked-down profile: the tap does nothing rather than crash. */
fun Context.openUrl(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
}

fun Context.copyText(label: String, text: String) =
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))

/**
 * A Binder call carries 1 MB, and a character can take three bytes of it. Over that the copy
 * crashes the app, or says it worked and cannot be pasted.
 */
private const val MAX_CLIP_CHARS = 250_000

/** A log without its colour codes. Of one too long for the clipboard the end, where the reason for a failure is. */
fun Context.copyLog(label: String, lines: List<String>) {
    val text = lines.joinToString("\n") { AnsiColorParser.stripAnsi(it) }
    copyText(label, text.takeLast(MAX_CLIP_CHARS))
    val message = if (text.length > MAX_CLIP_CHARS) R.string.logs_end_copied else R.string.logs_copied
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}
