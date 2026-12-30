package io.casehub.neocortex.mindmap.intelligence.consolidation.trajectory;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrajectoryUtilsTest {

    @Test
    void trendInsufficientWithSingleValue() {
        assertThat(TrajectoryUtils.trend(List.of(1.0), 0.1)).isEqualTo(TrendDirection.INSUFFICIENT);
    }

    @Test
    void trendInsufficientWithEmptyList() {
        assertThat(TrajectoryUtils.trend(List.of(), 0.1)).isEqualTo(TrendDirection.INSUFFICIENT);
    }

    @Test
    void trendIncreasingWhenSecondHalfHigher() {
        assertThat(TrajectoryUtils.trend(List.of(0.1, 0.2, 0.5, 0.8), 0.1))
                .isEqualTo(TrendDirection.INCREASING);
    }

    @Test
    void trendDecreasingWhenSecondHalfLower() {
        assertThat(TrajectoryUtils.trend(List.of(0.8, 0.9, 0.2, 0.1), 0.1))
                .isEqualTo(TrendDirection.DECREASING);
    }

    @Test
    void trendStableWhenDiffWithinThreshold() {
        assertThat(TrajectoryUtils.trend(List.of(0.5, 0.5, 0.55, 0.55), 0.1))
                .isEqualTo(TrendDirection.STABLE);
    }

    @Test
    void trendWithTwoValues() {
        assertThat(TrajectoryUtils.trend(List.of(0.0, 1.0), 0.1))
                .isEqualTo(TrendDirection.INCREASING);
    }

    @Test
    void trendWithOddNumberOfValues() {
        assertThat(TrajectoryUtils.trend(List.of(0.1, 0.2, 0.3, 0.8, 0.9), 0.1))
                .isEqualTo(TrendDirection.INCREASING);
    }

    @Test
    void extractYearFromDecade() {
        assertThat(TrajectoryUtils.extractYear("1830s")).isEqualTo(1830);
    }

    @Test
    void extractYearFromRange() {
        assertThat(TrajectoryUtils.extractYear("1859-1870")).isEqualTo(1859);
    }

    @Test
    void extractYearFromDescriptive() {
        assertThat(TrajectoryUtils.extractYear("Early career")).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void extractYearFromNull() {
        assertThat(TrajectoryUtils.extractYear(null)).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void extractYearFromBlank() {
        assertThat(TrajectoryUtils.extractYear("  ")).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    void extractYearFromMixed() {
        assertThat(TrajectoryUtils.extractYear("Born in 1809")).isEqualTo(1809);
    }
}
