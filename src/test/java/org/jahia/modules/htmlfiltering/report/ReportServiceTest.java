package org.jahia.modules.htmlfiltering.report;

import org.junit.Test;

import java.lang.annotation.Annotation;

import static org.junit.Assert.assertEquals;

public class ReportServiceTest {

    @Test
    public void GIVEN_no_maxItems_WHEN_reading_the_limit_THEN_the_report_stops_at_2000_items() {
        assertEquals(2000, ReportService.maxItems(config(ReportService.MAX_ITEMS)));
    }

    @Test
    public void GIVEN_maxItems_within_the_range_WHEN_reading_the_limit_THEN_the_report_stops_at_the_configured_value() {
        assertEquals(1, ReportService.maxItems(config(1)));
        assertEquals(500, ReportService.maxItems(config(500)));
        assertEquals(2000, ReportService.maxItems(config(2000)));
    }

    @Test
    public void GIVEN_maxItems_out_of_the_range_WHEN_reading_the_limit_THEN_the_report_stops_at_2000_items() {
        assertEquals(2000, ReportService.maxItems(config(2001)));
        assertEquals(2000, ReportService.maxItems(config(10_000)));
        assertEquals(2000, ReportService.maxItems(config(0)));
        assertEquals(2000, ReportService.maxItems(config(-1)));
    }

    private static ReportService.Config config(int maxItems) {
        return new ReportService.Config() {
            @Override
            public int maxItems() {
                return maxItems;
            }

            @Override
            public int batchSize() {
                return 100;
            }

            @Override
            public long pauseMillis() {
                return 100;
            }

            @Override
            public Class<? extends Annotation> annotationType() {
                return ReportService.Config.class;
            }
        };
    }
}
