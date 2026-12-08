package online.taxcore.pos.utils

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

class SdcDateTimeTest {

    private val belgrade = TimeZone.getTimeZone("Europe/Belgrade")

    @Test
    fun utcWithoutOffsetIsConvertedToLocalTime() {
        assertEquals(
            "2026-12-05T04:35:13+01:00",
            SdcDateTime.withLocalOffset("2026-12-05T03:35:13", belgrade)
        )
    }

    @Test
    fun summerTimeUsesTheSummerOffset() {
        assertEquals(
            "2026-07-15T14:00:00+02:00",
            SdcDateTime.withLocalOffset("2026-07-15T12:00:00", belgrade)
        )
    }

    @Test
    fun fractionIsAccepted() {
        assertEquals(
            "2026-12-05T04:35:13+01:00",
            SdcDateTime.withLocalOffset("2026-12-05T03:35:13.8478501", belgrade)
        )
    }

    @Test
    fun dateRollsOverMidnight() {
        assertEquals(
            "2027-01-01T00:30:00+01:00",
            SdcDateTime.withLocalOffset("2026-12-31T23:30:00", belgrade)
        )
        assertEquals(
            "2026-12-04T19:30:00-05:00",
            SdcDateTime.withLocalOffset("2026-12-05T00:30:00", TimeZone.getTimeZone("America/New_York"))
        )
    }

    @Test
    fun valuesWithAnOffsetAreUnchanged() {
        listOf(
            "2026-12-05T04:35:13+01:00",
            "2026-12-05T04:38:20.8478501+01:00",
            "2026-12-05T03:35:13Z",
            "2026-12-05T03:35:13.123Z",
            "2026-12-05T04:35:13+0100"
        ).forEach {
            assertEquals(it, SdcDateTime.withLocalOffset(it, belgrade))
        }
    }

    @Test
    fun garbageIsUnchanged() {
        listOf(
            "",
            "null",
            "not a date",
            "2026-12-05",
            "2026-12-05 03:35:13",
            "2026-13-45T99:99:99"
        ).forEach {
            assertEquals(it, SdcDateTime.withLocalOffset(it, belgrade))
        }
    }
}
