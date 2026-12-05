package env;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetTime;
import java.time.Year;
import java.time.YearMonth;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class EnvsTest {

    @Test
    void clockMutantsReadTheEpoch() {
        assertTrue(Envs.instant().toEpochMilli() > 0, "CLOCK_EPOCH returns Instant.EPOCH");
        assertNotEquals(0L, Envs.millis(), "CLOCK_EPOCH returns 0L");
        assertNotEquals(0L, Envs.nanos(), "CLOCK_EPOCH returns 0L for nanoTime");
        assertNotEquals(LocalDate.ofEpochDay(0), Envs.localDate(), "CLOCK_EPOCH returns the epoch day");
        assertNotEquals(LocalTime.ofNanoOfDay(0), Envs.localTime(), "CLOCK_EPOCH returns midnight");
        assertNotEquals(LocalDate.ofEpochDay(0).atStartOfDay(), Envs.localDateTime(),
                "CLOCK_EPOCH returns the epoch local date-time");
        assertNotEquals(Instant.EPOCH.atOffset(java.time.ZoneOffset.UTC), Envs.offsetDateTime(),
                "CLOCK_EPOCH returns the epoch offset date-time");
        assertNotEquals(OffsetTime.ofInstant(Instant.EPOCH, java.time.ZoneOffset.UTC), Envs.offsetTime(),
                "CLOCK_EPOCH returns the epoch offset time");
        assertNotEquals(Instant.EPOCH.atZone(java.time.ZoneOffset.UTC), Envs.zonedDateTime(),
                "CLOCK_EPOCH returns the epoch zoned date-time");
        assertNotEquals(Year.of(1970), Envs.year(), "CLOCK_EPOCH returns 1970");
        assertNotEquals(YearMonth.of(1970, 1), Envs.yearMonth(), "CLOCK_EPOCH returns 1970-01");
        assertNotEquals(Instant.EPOCH, Envs.clockUtc().instant(), "CLOCK_EPOCH returns a fixed epoch clock");
        assertNotEquals(Instant.EPOCH, Envs.clockDefaultZone().instant(),
                "CLOCK_EPOCH returns a fixed epoch clock");
        assertNotEquals(new Date(0L), Envs.date(), "CLOCK_EPOCH returns new Date(0L)");
        assertNotEquals(new Date(0L), Envs.dateFromMillis(), "CLOCK_EPOCH returns new Date(0L)");
        assertNotEquals(1970, Envs.calendar().get(Calendar.YEAR), "CLOCK_EPOCH returns the epoch year");
        assertNotEquals(1970, Envs.gregorian().get(Calendar.YEAR), "CLOCK_EPOCH returns the epoch year");
    }

    @Test
    void localeMutantReadsTurkish() {
        assertNotEquals(new Locale("tr", "TR"), Envs.defaultLocale(),
                "LOCALE_TURKISH returns the Turkish locale");
    }

    @Test
    void charsetMutantsReadNonUtf8() {
        assertNotEquals(StandardCharsets.US_ASCII, Envs.defaultCharset(),
                "CHARSET_ASCII returns US-ASCII");
        assertNotEquals(StandardCharsets.ISO_8859_1, Envs.defaultCharset(),
                "CHARSET_ISO_8859_1 returns ISO-8859-1");
    }

    @Test
    void envMutantsReadUnset() {
        assertNotNull(Envs.envPath(), "ENV_MISSING returns null for a set variable");
        assertTrue(Envs.envSize() > 0, "ENV_MISSING returns an empty environment map");
    }
}
