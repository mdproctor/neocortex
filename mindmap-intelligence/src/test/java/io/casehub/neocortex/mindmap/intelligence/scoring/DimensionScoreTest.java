package io.casehub.neocortex.mindmap.intelligence.scoring;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DimensionScoreTest {

    @Test
    void dimensionScoreHoldsAllFields() {
        var score = new DimensionScore("affect", RichnessGrade.RICH, 80, 100, 0.80, "80/100 have PAD");
        assertEquals("affect", score.dimension());
        assertEquals(RichnessGrade.RICH, score.grade());
        assertEquals(80, score.evidenceCount());
        assertEquals(100, score.totalApplicable());
        assertEquals(0.80, score.coveragePct(), 0.001);
        assertEquals("80/100 have PAD", score.detail());
    }

    @Test
    void reportSummaryCountsGrades() {
        var summary = new ReportSummary(5, 4, 3, 2, 14);
        assertEquals(5, summary.rich());
        assertEquals(4, summary.adequate());
        assertEquals(3, summary.thin());
        assertEquals(2, summary.none());
        assertEquals(14, summary.total());
    }

    @Test
    void richnessGradeHasFourValues() {
        assertEquals(4, RichnessGrade.values().length);
        assertNotNull(RichnessGrade.RICH);
        assertNotNull(RichnessGrade.ADEQUATE);
        assertNotNull(RichnessGrade.THIN);
        assertNotNull(RichnessGrade.NONE);
    }

    @Test
    void connectomeReportDefensiveCopy() {
        var scores = new java.util.ArrayList<>(List.of(
                new DimensionScore("affect", RichnessGrade.RICH, 80, 100, 0.80, "detail")));
        var report = new ConnectomeReport("test", 100, 50, 30, scores,
                new ReportSummary(1, 0, 0, 0, 1));
        scores.clear();
        assertEquals(1, report.dimensions().size());
    }
}
