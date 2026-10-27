package com.astrako.sfzplayer.ui

import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    val digit = (ln(bytes.toDouble()) / ln(1024.0)).toInt()
    val value = bytes / 1024.0.pow(digit.toDouble())
    return if (value >= 100) {
        String.format(Locale.getDefault(), "%.0f %s", value, units[digit - 1])
    } else {
        String.format(Locale.getDefault(), "%.1f %s", value, units[digit - 1])
    }
}

fun formatDate(millis: Long): String {
    if (millis <= 0L) return ""
    return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
}
