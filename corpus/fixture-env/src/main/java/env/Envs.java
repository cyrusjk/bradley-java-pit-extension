package env;

import java.nio.charset.Charset;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Year;
import java.time.YearMonth;
import java.time.ZonedDateTime;
import java.util.Calendar;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.Locale;

/**
 * One method per matched environment site; each returns a non-boundary value so the boundary mutant
 * is observably different and killed. Exercises the full Surface table, not just the blind-test
 * sample — including the constructor and legacy-date sites the acceptance tests do not reach.
 */
public final class Envs {

    private Envs() {
    }

    public static Instant instant() {
        return Instant.now();
    }

    public static long millis() {
        return System.currentTimeMillis();
    }

    public static long nanos() {
        return System.nanoTime();
    }

    public static LocalDate localDate() {
        return LocalDate.now();
    }

    public static LocalTime localTime() {
        return LocalTime.now();
    }

    public static LocalDateTime localDateTime() {
        return LocalDateTime.now();
    }

    public static OffsetDateTime offsetDateTime() {
        return OffsetDateTime.now();
    }

    public static OffsetTime offsetTime() {
        return OffsetTime.now();
    }

    public static ZonedDateTime zonedDateTime() {
        return ZonedDateTime.now();
    }

    public static Year year() {
        return Year.now();
    }

    public static YearMonth yearMonth() {
        return YearMonth.now();
    }

    public static Clock clockUtc() {
        return Clock.systemUTC();
    }

    public static Clock clockDefaultZone() {
        return Clock.systemDefaultZone();
    }

    public static Date date() {
        return new Date();
    }

    public static Date dateFromMillis() {
        return new Date(123_456_789L);
    }

    public static Calendar calendar() {
        return Calendar.getInstance();
    }

    public static GregorianCalendar gregorian() {
        return new GregorianCalendar();
    }

    public static Locale defaultLocale() {
        return Locale.getDefault();
    }

    public static Charset defaultCharset() {
        return Charset.defaultCharset();
    }

    public static String envPath() {
        return System.getenv("PATH");
    }

    public static int envSize() {
        return System.getenv().size();
    }
}
