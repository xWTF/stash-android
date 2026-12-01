package wtf.x.android.stash.core.util

import android.content.res.Resources
import wtf.x.android.stash.R
import wtf.x.android.stash.data.model.RatingDisplayMode
import java.util.Locale
import kotlin.math.roundToInt

object Formatters {

    fun formatDuration(seconds: Double?): String {
        if (seconds == null || seconds <= 0.0) return "0:00"
        val total = seconds.roundToInt()
        val hrs = total / 3600
        val mins = (total % 3600) / 60
        val secs = total % 60
        return if (hrs > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024
        val gb = mb * 1024
        val tb = gb * 1024
        return when {
            bytes >= tb -> String.format(Locale.US, "%.2f TB", bytes / tb)
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatBytes(bytes: Double): String = formatBytes(bytes.toLong())

    fun formatResolutionBadge(width: Int, height: Int): String? {
        val shortSide = minOf(width, height)
        val longSide = maxOf(width, height)
        if (shortSide <= 0 || longSide <= 0) return null
        return when {
            longSide >= 7680 || shortSide >= 4320 -> "8K"
            longSide >= 3840 || shortSide >= 2160 -> "4K"
            shortSide >= 1440 -> "2K"
            shortSide >= 1080 -> "1080p"
            shortSide >= 720 -> "720p"
            shortSide >= 480 -> "480p"
            else -> "${width}×${height}"
        }
    }

    fun formatRating(rating100: Int?, mode: RatingDisplayMode): String? {
        if (rating100 == null || rating100 <= 0) return null
        return when (mode) {
            RatingDisplayMode.STARS_5 -> {
                val stars = rating100 / 20.0
                if (rating100 % 20 == 0) {
                    "★ ${rating100 / 20}"
                } else {
                    String.format(Locale.US, "★ %.1f", stars)
                }
            }
            RatingDisplayMode.SCORE_100 -> rating100.toString()
        }
    }

    fun formatGender(resources: Resources, gender: String?): String? {
        return when (gender?.uppercase(Locale.US)) {
            "FEMALE" -> resources.getString(R.string.gender_female)
            "MALE" -> resources.getString(R.string.gender_male)
            "TRANSGENDER_FEMALE" -> resources.getString(R.string.gender_trans_female)
            "TRANSGENDER_MALE" -> resources.getString(R.string.gender_trans_male)
            "NON_BINARY" -> resources.getString(R.string.gender_non_binary)
            "INTERSEX" -> resources.getString(R.string.gender_intersex)
            else -> gender?.takeIf { it.isNotBlank() }
        }
    }

    fun countryFlagEmoji(isoCountry: String?): String {
        val code = isoCountry?.trim()?.uppercase(Locale.US) ?: return ""
        if (code.length != 2 || !code.all { it in 'A'..'Z' }) return code
        val first = Character.codePointAt(code, 0) - 0x41 + 0x1F1E6
        val second = Character.codePointAt(code, 1) - 0x41 + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second)) + " " + code
    }
}
