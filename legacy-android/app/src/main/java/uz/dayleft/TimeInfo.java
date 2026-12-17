package uz.dayleft;

import java.time.ZonedDateTime;
import java.util.Locale;

final class TimeInfo {
    static final int DAY = 0, MONTH = 1, YEAR = 2;
    static final int U_DAYS = 0, U_HOURS = 1, U_MIN = 2, U_SEC = 3, U_EXACT = 4;
    static final String[] SCOPES = {"День", "Месяц", "Год"};
    static final String[] UNITS = {"Дни", "Часы", "Минуты", "Секунды", "Точно"};

    private TimeInfo() {}

    /** @return {startMillis, endMillis} of the current day / month / year. */
    private static long[] bounds(int scope, ZonedDateTime now) {
        ZonedDateTime start, end;
        switch (scope) {
            case DAY:
                start = now.toLocalDate().atStartOfDay(now.getZone());
                end = start.plusDays(1);
                break;
            case MONTH:
                start = now.toLocalDate().withDayOfMonth(1).atStartOfDay(now.getZone());
                end = start.plusMonths(1);
                break;
            default:
                start = now.toLocalDate().withDayOfYear(1).atStartOfDay(now.getZone());
                end = start.plusYears(1);
        }
        return new long[]{start.toInstant().toEpochMilli(), end.toInstant().toEpochMilli()};
    }

    static double fraction(int scope, ZonedDateTime now) {
        long[] b = bounds(scope, now);
        double f = (now.toInstant().toEpochMilli() - b[0]) / (double) (b[1] - b[0]);
        return Math.max(0, Math.min(1, f));
    }

    static long remainingMs(int scope, ZonedDateTime now) {
        long[] b = bounds(scope, now);
        return Math.max(0, b[1] - now.toInstant().toEpochMilli());
    }

    static String percent(double fraction, int decimals) {
        return String.format(Locale.US, "%." + decimals + "f%%", fraction * 100);
    }

    static String remaining(int scope, int unit, ZonedDateTime now) {
        long rem = remainingMs(scope, now);
        switch (unit) {
            case U_DAYS:
                return String.format(Locale.US, "%.2f д", rem / 86400000.0);
            case U_HOURS:
                return String.format(Locale.US, "%.2f ч", rem / 3600000.0);
            case U_MIN:
                return String.format(Locale.US, "%.1f мин", rem / 60000.0);
            case U_SEC:
                return String.format(Locale.US, "%d сек", rem / 1000);
            default:
                long d = rem / 86400000L;
                long h = (rem / 3600000L) % 24;
                long m = (rem / 60000L) % 60;
                long s = (rem / 1000L) % 60;
                long t = (rem % 1000L) / 100;
                return String.format(Locale.US, "%dд %02d:%02d:%02d.%d", d, h, m, s, t);
        }
    }
}
