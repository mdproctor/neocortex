package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class TrajectoryUtils {

    private static final Pattern YEAR_PATTERN = Pattern.compile("(\\d{4})");

    private TrajectoryUtils() {}

    static TrendDirection trend(List<Double> values, double threshold) {
        if (values.size() < 2) return TrendDirection.INSUFFICIENT;
        int mid = values.size() / 2;
        double firstHalf = values.subList(0, mid).stream().mapToDouble(d -> d).average().orElse(0);
        double secondHalf = values.subList(mid, values.size()).stream().mapToDouble(d -> d).average().orElse(0);
        double diff = secondHalf - firstHalf;
        if (diff > threshold) return TrendDirection.INCREASING;
        if (diff < -threshold) return TrendDirection.DECREASING;
        return TrendDirection.STABLE;
    }

    static int extractYear(String period) {
        if (period == null || period.isBlank()) return Integer.MAX_VALUE;
        Matcher m = YEAR_PATTERN.matcher(period);
        if (m.find()) return Integer.parseInt(m.group(1));
        return Integer.MAX_VALUE;
    }
}
