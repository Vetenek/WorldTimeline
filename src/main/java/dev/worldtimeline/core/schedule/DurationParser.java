package dev.worldtimeline.core.schedule;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DurationParser {
    private static final Pattern WHOLE = Pattern.compile("(?:\\d{1,6}[hms])+");
    private static final Pattern PART = Pattern.compile("(\\d{1,6})([hms])");

    private DurationParser() {
    }

    public static long parseMillis(String text) {
        String normalized = text.trim().toLowerCase();
        if (!WHOLE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Use a duration such as 90s, 15m, 2h or 1h30m");
        }
        Matcher matcher = PART.matcher(normalized);
        long total = 0;
        while (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            total += amount * switch (matcher.group(2)) {
                case "h" -> 3_600_000L;
                case "m" -> 60_000L;
                default -> 1_000L;
            };
        }
        if (total < ScheduleConfig.MIN_INTERVAL_MILLIS || total > ScheduleConfig.MAX_INTERVAL_MILLIS) {
            throw new IllegalArgumentException("Interval must be between 10s and 7 days");
        }
        return total;
    }

    public static String format(long millis) {
        long seconds = Math.max(0, millis) / 1000;
        long hours = seconds / 3600;
        long minutes = seconds % 3600 / 60;
        long rest = seconds % 60;
        StringBuilder builder = new StringBuilder();
        if (hours > 0) {
            builder.append(hours).append("h");
        }
        if (minutes > 0) {
            builder.append(minutes).append("m");
        }
        if (rest > 0 || builder.isEmpty()) {
            builder.append(rest).append("s");
        }
        return builder.toString();
    }
}
