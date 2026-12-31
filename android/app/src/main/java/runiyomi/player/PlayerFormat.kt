package runiyomi.player

import java.util.Locale

/** 65 seconds as 1:05, and 1:01:05 for an hour more. */
fun formatTime(seconds: Long): String {
    val all = seconds.coerceAtLeast(0)
    val hours = all / 3600
    val minutes = all / 60 % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, all % 60)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, all % 60)
    }
}

/** 150 as 1.5x. */
fun formatSpeed(percent: Int): String {
    val decimals = percent % 100
    return when {
        decimals == 0 -> "${percent / 100}x"
        decimals % 10 == 0 -> "${percent / 100}.${decimals / 10}x"
        else -> String.format(Locale.ROOT, "%d.%02dx", percent / 100, decimals)
    }
}
