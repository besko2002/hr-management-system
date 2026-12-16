package com.example.hr.report;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class AnomalyMathTest {

    @Test
    void computesPopulationMeanAndStandardDeviationAccurately() {
        double[] values = {0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 600.0};
        double mean = ReportService.mean(values);
        double std = ReportService.stdDev(values, mean);

        assertThat(mean).isCloseTo(60.0, within(0.001));
        assertThat(std).isCloseTo(180.0, within(0.001));
        // Outlier z-score = (600 - 60) / 180 = 3.0 -> HIGH severity
        assertThat((600.0 - mean) / std).isCloseTo(3.0, within(0.001));
    }

    @Test
    void handlesEmptyAndSingletonSamplesWithoutNaN() {
        assertThat(ReportService.mean(new double[0])).isEqualTo(0.0);
        assertThat(ReportService.stdDev(new double[0], 0.0)).isEqualTo(0.0);
        assertThat(ReportService.stdDev(new double[] {42.0}, 42.0)).isEqualTo(0.0);
    }
}
