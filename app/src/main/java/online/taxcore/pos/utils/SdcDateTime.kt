package online.taxcore.pos.utils

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

object SdcDateTime {

    private val utcWithoutOffset = Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(\.\d+)?""")

    /**
     * Get Last Signed Invoice returns sdcDateTime in UTC without an offset, while
     * Create Invoice returns it in local time with an offset. The journal reads the
     * first 19 characters as local time, so a value without an offset is converted
     * from UTC to [zone] and written with its offset. Any other value, or a date that
     * does not exist, is returned unchanged.
     */
    fun withLocalOffset(value: String, zone: TimeZone = TimeZone.getDefault()): String {
        if (utcWithoutOffset.matches(value).not()) return value

        val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
            isLenient = false
        }
        val formatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = zone
        }

        val date = parser.parse(value.substring(0, 19), ParsePosition(0)) ?: return value

        return formatter.format(date)
    }
}
