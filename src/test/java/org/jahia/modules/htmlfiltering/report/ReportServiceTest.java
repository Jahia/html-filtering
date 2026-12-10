package org.jahia.modules.htmlfiltering.report;

import org.jahia.modules.htmlfiltering.PolicyResolver;
import org.jahia.services.scheduler.BackgroundJob;
import org.junit.Test;
import org.quartz.JobDetail;

import javax.jcr.RepositoryException;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ReportServiceTest {

    private static final long NOW = 1_800_000_000_000L;

    @Test
    public void GIVEN_the_configuration_definition_WHEN_reading_the_default_of_maxItems_THEN_it_is_2000() throws NoSuchMethodException {
        assertEquals(2000, ReportService.Config.class.getMethod("maxItems").getDefaultValue());
    }

    @Test
    public void GIVEN_maxItems_within_the_range_WHEN_reading_the_limit_THEN_the_report_stops_at_the_configured_value() {
        assertEquals(1, ReportService.maxItems(config(1, 100, 100)));
        assertEquals(500, ReportService.maxItems(config(500, 100, 100)));
        assertEquals(2000, ReportService.maxItems(config(2000, 100, 100)));
        assertNull(ReportService.rangeWarning(config(2000, 1, 0)));
    }

    @Test
    public void GIVEN_maxItems_out_of_the_range_WHEN_reading_the_limit_THEN_the_report_stops_at_2000_items_and_warns() {
        for (int value : new int[]{2001, 10_000, 0, -1}) {
            assertEquals(2000, ReportService.maxItems(config(value, 100, 100)));
            String warning = ReportService.rangeWarning(config(value, 100, 100));
            assertNotNull(warning);
            assertTrue(warning, warning.contains("maxItems=" + value));
        }
    }

    @Test
    public void GIVEN_a_batch_size_or_a_pause_out_of_the_range_WHEN_reading_them_THEN_the_report_uses_the_nearest_valid_value_and_warns() {
        ReportService.Config config = config(2000, 0, -5);
        assertEquals(1, ReportService.batchSize(config));
        assertEquals(0, ReportService.pauseMillis(config));
        String warning = ReportService.rangeWarning(config);
        assertTrue(warning, warning.contains("batchSize=0") && warning.contains("pauseMillis=-5"));
    }

    @Test
    public void GIVEN_no_job_and_no_stored_report_WHEN_resolving_THEN_the_report_never_ran() {
        assertNull(ReportService.resolve(null, null, null, NOW, 2000, 0));
    }

    @Test
    public void GIVEN_a_pending_job_that_has_not_stored_its_start_WHEN_resolving_THEN_the_report_runs_from_the_job_creation() {
        JobDetail job = job(NOW - 5_000, null);
        Report previous = stored(ReportStatus.DONE, NOW - 100_000, 3);

        Report report = ReportService.resolve(previous, job, null, NOW, 1500, 0);

        assertEquals(ReportStatus.RUNNING, report.getStatus());
        assertEquals(NOW - 5_000, report.getStarted().getTimeInMillis());
        assertEquals(0, report.getItemCount());
        assertEquals(1500, report.getMaxItems());
    }

    @Test
    public void GIVEN_a_pending_job_that_stored_its_start_WHEN_resolving_THEN_the_stored_run_is_shown() {
        JobDetail job = job(NOW - 5_000, null);
        Report running = stored(ReportStatus.RUNNING, NOW - 5_000, 7);

        assertSame(running, ReportService.resolve(running, job, null, NOW, 2000, 0));
    }

    @Test
    public void GIVEN_a_job_whose_run_stored_its_end_WHEN_resolving_THEN_the_stored_run_is_shown() {
        JobDetail job = job(NOW - 60_000, NOW - 50_000);
        Report done = stored(ReportStatus.LIMIT_REACHED, NOW - 60_000, 2000);

        assertSame(done, ReportService.resolve(done, null, job, NOW, 2000, 0));
    }

    @Test
    public void GIVEN_a_job_that_just_ended_and_whose_end_is_not_replicated_yet_WHEN_resolving_THEN_the_report_still_runs() {
        JobDetail job = job(NOW - 30_000, NOW - 1_000);
        Report running = stored(ReportStatus.RUNNING, NOW - 30_000, 12);

        assertSame(running, ReportService.resolve(running, null, job, NOW, 2000, 0));
        assertEquals(ReportStatus.RUNNING, ReportService.resolve(null, null, job, NOW, 2000, 0).getStatus());
    }

    @Test
    public void GIVEN_a_job_that_ended_long_ago_without_storing_its_end_WHEN_resolving_THEN_the_run_failed() {
        JobDetail job = job(NOW - 600_000, NOW - 500_000);
        Report running = stored(ReportStatus.RUNNING, NOW - 600_000, 12);

        Report report = ReportService.resolve(running, null, job, NOW, 2000, 0);

        assertEquals(ReportStatus.FAILED, report.getStatus());
        assertEquals(12, report.getItemCount());
        assertEquals(ReportStatus.FAILED, ReportService.resolve(null, null, job, NOW, 2000, 0).getStatus());
    }

    @Test
    public void GIVEN_a_job_older_than_the_stored_run_WHEN_resolving_THEN_the_previous_run_does_not_count_as_this_job() {
        JobDetail job = job(NOW - 600_000, NOW - 500_000);
        Report other = stored(ReportStatus.DONE, NOW - 100_000, 4);

        Report report = ReportService.resolve(other, null, job, NOW, 2000, 0);

        assertEquals(ReportStatus.FAILED, report.getStatus());
        assertEquals(0, report.getItemCount());
    }

    @Test
    public void GIVEN_a_report_stored_without_the_creation_of_its_job_WHEN_resolving_THEN_its_start_tells_its_job() {
        JobDetail job = job(NOW - 600_000, NOW - 500_000);
        Report done = new Report(ReportStatus.DONE, "default", calendar(NOW - 599_000), calendar(NOW - 550_000), null,
                2000, 20, Collections.emptyList());
        Report older = new Report(ReportStatus.DONE, "default", calendar(NOW - 700_000), calendar(NOW - 650_000), null,
                2000, 20, Collections.emptyList());

        assertSame(done, ReportService.resolve(done, null, job, NOW, 2000, 0));
        assertEquals(ReportStatus.FAILED, ReportService.resolve(older, null, job, NOW, 2000, 0).getStatus());
    }

    @Test
    public void GIVEN_a_site_created_after_the_report_and_the_job_WHEN_resolving_THEN_the_report_of_the_deleted_site_is_ignored() {
        JobDetail job = job(NOW - 600_000, NOW - 500_000);
        Report done = stored(ReportStatus.DONE, NOW - 600_000, 20);
        long siteCreated = NOW - 60_000;

        assertNull(ReportService.resolve(done, null, job, NOW, 2000, siteCreated));
        assertNull(ReportService.resolve(null, job(NOW - 600_000, null), null, NOW, 2000, siteCreated));
        assertSame(done, ReportService.resolve(done, null, job, NOW, 2000, NOW - 900_000));
    }

    @Test
    public void GIVEN_a_running_report_and_no_job_WHEN_resolving_THEN_the_restart_of_the_processing_node_ended_it() {
        Report running = stored(ReportStatus.RUNNING, NOW - 60_000, 9);

        Report report = ReportService.resolve(running, null, null, NOW, 2000, 0);

        assertEquals(ReportStatus.FAILED, report.getStatus());
        assertEquals(9, report.getItemCount());
        assertNull(report.getFinished());
    }

    @Test
    public void GIVEN_a_run_in_progress_WHEN_a_second_run_starts_THEN_it_waits_for_the_end_of_the_first() throws Exception {
        ReportService service = service(null);
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        RecordingStore first = new RecordingStore() {
            @Override
            public void start(String siteKey, String workspace, Calendar jobCreated, int maxItems) {
                super.start(siteKey, workspace, jobCreated, maxItems);
                firstStarted.countDown();
                try {
                    releaseFirst.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        RecordingStore second = new RecordingStore();
        Thread firstRun = runInThread(service, "a", first);
        assertTrue(firstStarted.await(10, TimeUnit.SECONDS));

        Thread secondRun = runInThread(service, "b", second);
        secondRun.join(500);
        assertTrue("the second run starts before the first one ends", second.calls.isEmpty());

        releaseFirst.countDown();
        firstRun.join(10_000);
        secondRun.join(10_000);
        assertEquals(List.of("purge", "start a", "finish a FAILED"), first.calls);
        assertEquals(List.of("purge", "start b", "finish b FAILED"), second.calls);
    }

    @Test
    public void GIVEN_a_run_that_fails_WHEN_it_ends_THEN_the_report_is_stored_as_failed_and_the_error_is_thrown() throws Exception {
        PolicyResolver resolver = mock(PolicyResolver.class);
        when(resolver.resolvePolicy("a", "default")).thenThrow(new IllegalStateException("broken"));
        RecordingStore store = new RecordingStore();

        try {
            service(resolver).run("a", "default", calendar(NOW), store);
            fail("the run must throw the error of the scan");
        } catch (IllegalStateException e) {
            assertEquals("broken", e.getMessage());
        }
        assertEquals(List.of("purge", "start a", "finish a FAILED"), store.calls);
    }

    @Test
    public void GIVEN_a_run_that_fails_and_a_store_that_fails_WHEN_it_ends_THEN_the_error_of_the_run_keeps_the_store_error() throws Exception {
        PolicyResolver resolver = mock(PolicyResolver.class);
        when(resolver.resolvePolicy("a", "default")).thenThrow(new IllegalStateException("broken"));
        RecordingStore store = new RecordingStore() {
            @Override
            public void finish(String siteKey, ReportStatus status, List<ReportItem> items) throws RepositoryException {
                throw new RepositoryException("store down");
            }
        };

        try {
            service(resolver).run("a", "default", calendar(NOW), store);
            fail("the run must throw the error of the scan");
        } catch (IllegalStateException e) {
            assertEquals("broken", e.getMessage());
            assertEquals("store down", e.getSuppressed()[0].getMessage());
        }
    }

    @Test
    public void GIVEN_no_policy_for_the_site_WHEN_running_THEN_the_report_is_stored_as_failed_and_not_as_clean() throws Exception {
        RecordingStore store = new RecordingStore();

        service(null).run("a", "default", calendar(NOW), store);

        assertEquals(List.of("purge", "start a", "finish a FAILED"), store.calls);
    }

    private static class RecordingStore implements ReportService.Store {
        final List<String> calls = Collections.synchronizedList(new ArrayList<>());

        @Override
        public void start(String siteKey, String workspace, Calendar jobCreated, int maxItems) {
            calls.add("start " + siteKey);
        }

        @Override
        public void progress(String siteKey, int itemCount) {
            calls.add("progress " + siteKey);
        }

        @Override
        public void finish(String siteKey, ReportStatus status, List<ReportItem> items) throws RepositoryException {
            calls.add("finish " + siteKey + " " + status);
        }

        @Override
        public List<String> deleteReportsOfDeletedSites() {
            calls.add("purge");
            return Collections.emptyList();
        }
    }

    /**
     * @param resolver the resolver of the policy, or <code>null</code> for a resolver that finds no policy
     */
    private static ReportService service(PolicyResolver resolver) {
        ReportService service = new ReportService();
        service.setPolicyResolver(resolver != null ? resolver : mock(PolicyResolver.class));
        service.activate(config(2000, 100, 0));
        return service;
    }

    private static Thread runInThread(ReportService service, String siteKey, ReportService.Store store) {
        Thread thread = new Thread(() -> {
            try {
                service.run(siteKey, "default", calendar(NOW), store);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        thread.start();
        return thread;
    }

    private static JobDetail job(long created, Long ended) {
        JobDetail job = new JobDetail("job", "group", ReportJob.class);
        job.getJobDataMap().put(BackgroundJob.JOB_CREATED, new Date(created));
        job.getJobDataMap().put(ReportJob.WORKSPACE, "default");
        if (ended != null) {
            job.getJobDataMap().put(BackgroundJob.JOB_END, String.valueOf(ended));
        }
        return job;
    }

    private static Report stored(ReportStatus status, long jobCreated, int itemCount) {
        Calendar created = calendar(jobCreated);
        List<ReportItem> items = Collections.emptyList();
        return new Report(status, "default", calendar(jobCreated + 100), status == ReportStatus.RUNNING ? null : calendar(jobCreated + 900),
                created, 2000, itemCount, items);
    }

    private static Calendar calendar(long millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        return calendar;
    }

    private static ReportService.Config config(int maxItems, int batchSize, long pauseMillis) {
        return new ReportService.Config() {
            @Override
            public int maxItems() {
                return maxItems;
            }

            @Override
            public int batchSize() {
                return batchSize;
            }

            @Override
            public long pauseMillis() {
                return pauseMillis;
            }

            @Override
            public Class<? extends Annotation> annotationType() {
                return ReportService.Config.class;
            }
        };
    }
}
