package org.jahia.modules.htmlfiltering.report;

import org.jahia.modules.htmlfiltering.Policy;
import org.jahia.modules.htmlfiltering.PolicyResolver;
import org.jahia.registries.ServicesRegistry;
import org.jahia.services.scheduler.BackgroundJob;
import org.jahia.services.scheduler.SchedulerService;
import org.osgi.service.component.annotations.Activate;
import org.osgi.service.component.annotations.Component;
import org.osgi.service.component.annotations.Modified;
import org.osgi.service.component.annotations.Reference;
import org.osgi.service.metatype.annotations.AttributeDefinition;
import org.osgi.service.metatype.annotations.Designate;
import org.osgi.service.metatype.annotations.ObjectClassDefinition;
import org.quartz.JobDetail;
import org.quartz.Scheduler;
import org.quartz.SchedulerException;
import org.quartz.Trigger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.jcr.RepositoryException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Runs the HTML filtering report of a site as a background job, and reads the result of its last run.
 * <p>
 * The job runs on the persistent scheduler, which Jahia starts on the processing node only.
 */
@Component(service = ReportService.class, configurationPid = "org.jahia.modules.htmlfiltering.report")
@Designate(ocd = ReportService.Config.class)
public class ReportService {

    private static final Logger logger = LoggerFactory.getLogger(ReportService.class);

    /**
     * The most items a report holds, whatever its configuration says.
     */
    static final int MAX_ITEMS = 2000;

    @ObjectClassDefinition(name = "HTML filtering report", description = "Limits of the HTML filtering report")
    public @interface Config {
        @AttributeDefinition(name = "Maximum number of items", description = "The report stops once it finds this number of items, at most 2000")
        int maxItems() default MAX_ITEMS;

        @AttributeDefinition(name = "Batch size", description = "The number of content nodes the report reads between two pauses, at least 1")
        int batchSize() default 100;

        @AttributeDefinition(name = "Pause", description = "The pause between two batches, in milliseconds, at least 0")
        long pauseMillis() default 100;
    }

    /**
     * The result of one read of the job store: the last run of a site, and whether a run waits or runs on the platform.
     */
    public static final class Lookup {
        private final Report report;
        private final boolean platformBusy;

        Lookup(Report report, boolean platformBusy) {
            this.report = report;
            this.platformBusy = platformBusy;
        }

        /**
         * @return the last run of the report of the site, or <code>null</code> if the report never ran on the site
         */
        public Report getReport() {
            return report;
        }

        public boolean isPlatformBusy() {
            return platformBusy;
        }
    }

    private static final Set<String> PENDING =
            Set.of(BackgroundJob.STATUS_ADDED, BackgroundJob.STATUS_SCHEDULED, BackgroundJob.STATUS_EXECUTING);

    /**
     * The time another node of the cluster takes to read what the processing node stored, with a margin.
     */
    static final long SYNC_DELAY_MILLIS = 60_000;

    /**
     * Two nodes of a cluster can each schedule a run before the job store shows the run of the other. Every run executes
     * on the processing node, so this lock keeps a second run waiting until the first one ends.
     */
    private static final ReentrantLock RUN_LOCK = new ReentrantLock();

    /**
     * Where a run writes its report. The job writes to the JCR, and the tests write elsewhere.
     */
    interface Store {
        void start(String siteKey, String workspace, Calendar jobCreated, int maxItems) throws RepositoryException;

        void progress(String siteKey, int itemCount) throws RepositoryException;

        void finish(String siteKey, ReportStatus status, List<ReportItem> items) throws RepositoryException;

        /**
         * @return the keys of the sites whose report it removed, since their site no longer exists
         */
        List<String> deleteReportsOfDeletedSites() throws RepositoryException;
    }

    private static final Store JCR_STORE = new Store() {
        @Override
        public void start(String siteKey, String workspace, Calendar jobCreated, int maxItems) throws RepositoryException {
            ReportStore.start(siteKey, workspace, jobCreated, maxItems);
        }

        @Override
        public void progress(String siteKey, int itemCount) throws RepositoryException {
            ReportStore.progress(siteKey, itemCount);
        }

        @Override
        public void finish(String siteKey, ReportStatus status, List<ReportItem> items) throws RepositoryException {
            ReportStore.finish(siteKey, status, items);
        }

        @Override
        public List<String> deleteReportsOfDeletedSites() throws RepositoryException {
            return ReportStore.deleteReportsOfDeletedSites();
        }
    };

    private PolicyResolver policyResolver;
    private volatile Config config;

    @Reference
    public void setPolicyResolver(PolicyResolver policyResolver) {
        this.policyResolver = policyResolver;
    }

    @Activate
    @Modified
    public void activate(Config config) {
        String warning = rangeWarning(config);
        if (warning != null) {
            logger.warn(warning);
        }
        this.config = config;
    }

    /**
     * @return the warning that names each value of the configuration that the report ignores, or <code>null</code> if
     * every value is in range
     */
    static String rangeWarning(Config config) {
        List<String> ignored = new ArrayList<>();
        if (config.maxItems() != maxItems(config)) {
            ignored.add("maxItems=" + config.maxItems() + " (1 to " + MAX_ITEMS + ", uses " + MAX_ITEMS + ")");
        }
        if (config.batchSize() != batchSize(config)) {
            ignored.add("batchSize=" + config.batchSize() + " (at least 1, uses 1)");
        }
        if (config.pauseMillis() != pauseMillis(config)) {
            ignored.add("pauseMillis=" + config.pauseMillis() + " (at least 0, uses 0)");
        }
        return ignored.isEmpty() ? null : "The HTML filtering report ignores values of the configuration "
                + "org.jahia.modules.htmlfiltering.report that are out of range: " + String.join(", ", ignored);
    }

    /**
     * @return the configured number of items at which a report stops, or {@link #MAX_ITEMS} if the configuration is out
     * of range
     */
    static int maxItems(Config config) {
        int value = config.maxItems();
        return value < 1 || value > MAX_ITEMS ? MAX_ITEMS : value;
    }

    static int batchSize(Config config) {
        return Math.max(config.batchSize(), 1);
    }

    static long pauseMillis(Config config) {
        return Math.max(config.pauseMillis(), 0);
    }

    /**
     * Reads the last run of the report of the site, and whether a run waits or runs on the platform. It reads the
     * triggers once, then the jobs of the site when none of them is pending.
     */
    public Lookup lookUp(String siteKey) throws RepositoryException, SchedulerException {
        List<JobDetail> pending = findPendingJobs();
        Optional<JobDetail> pendingOfSite = pending.stream().filter(job -> isOfSite(job, siteKey)).findFirst();
        Optional<JobDetail> last = pendingOfSite.isPresent() ? Optional.empty() : findLastJob(siteKey);
        Report report = resolve(ReportStore.read(siteKey), pendingOfSite.orElse(null), last.orElse(null),
                System.currentTimeMillis(), maxItems(config), ReportStore.siteCreated(siteKey));
        return new Lookup(report, !pending.isEmpty());
    }

    /**
     * Gives the state of the last run from what the processing node stored and from the jobs of the site.
     *
     * @param stored  the stored report, or <code>null</code>
     * @param pending the job of the site that waits or runs, or <code>null</code>
     * @param last    the job of the last run of the site, used when no job is pending, or <code>null</code>
     * @param now     the current time, in milliseconds
     * @param siteCreated the creation time of the site, in milliseconds: a report or a job older than the site belongs
     *                    to a deleted site with the same key
     * @return the last run, or <code>null</code> if the report never ran on the site
     */
    static Report resolve(Report stored, JobDetail pending, JobDetail last, long now, int maxItems, long siteCreated) {
        if (stored != null && stored.getStarted().getTimeInMillis() < siteCreated) {
            stored = null;
        }
        if (pending != null && created(pending).getTimeInMillis() < siteCreated) {
            pending = null;
        }
        if (last != null && created(last).getTimeInMillis() < siteCreated) {
            last = null;
        }
        if (pending != null) {
            return isRunOf(stored, pending) && stored.getStatus() == ReportStatus.RUNNING
                    ? stored : synthetic(ReportStatus.RUNNING, null, pending, maxItems);
        }
        if (last != null && !(isRunOf(stored, last) && stored.getStatus() != ReportStatus.RUNNING)) {
            // The processing node stores the end of a run, and another node of the cluster reads it a few seconds later.
            if (now - longValue(last, BackgroundJob.JOB_END) < SYNC_DELAY_MILLIS) {
                return isRunOf(stored, last) ? stored : synthetic(ReportStatus.RUNNING, null, last, maxItems);
            }
            return synthetic(ReportStatus.FAILED, isRunOf(stored, last) ? stored : null, last, maxItems);
        }
        // A restart of the processing node ends a run without storing its end.
        if (stored != null && stored.getStatus() == ReportStatus.RUNNING) {
            return new Report(ReportStatus.FAILED, stored.getWorkspace(), stored.getStarted(), null, stored.getJobCreated(),
                    stored.getMaxItems(), stored.getItemCount(), Collections.emptyList());
        }
        return stored;
    }

    /**
     * @param ownRun the stored start of the run of the job, or <code>null</code> if the job has not stored it
     */
    private static Report synthetic(ReportStatus status, Report ownRun, JobDetail job, int maxItems) {
        Calendar created = created(job);
        return new Report(status, job.getJobDataMap().getString(ReportJob.WORKSPACE),
                ownRun != null ? ownRun.getStarted() : created, null, created,
                ownRun != null ? ownRun.getMaxItems() : maxItems, ownRun != null ? ownRun.getItemCount() : 0,
                Collections.emptyList());
    }

    /**
     * A run stores the creation time of its job, which the node that scheduled it set: comparing two times of one
     * clock tells the run of a job from a previous run. A report stored without that time falls back on its start.
     */
    static boolean isRunOf(Report report, JobDetail job) {
        if (report == null) {
            return false;
        }
        Calendar created = created(job);
        return report.getJobCreated() == null ? !report.getStarted().before(created)
                : report.getJobCreated().getTimeInMillis() == created.getTimeInMillis();
    }

    static Calendar created(JobDetail job) {
        Calendar created = Calendar.getInstance();
        Object value = job.getJobDataMap().get(BackgroundJob.JOB_CREATED);
        if (value instanceof Date) {
            created.setTime((Date) value);
        } else {
            created.setTimeInMillis(0);
        }
        return created;
    }

    private static long longValue(JobDetail job, String key) {
        Object value = job.getJobDataMap().get(key);
        try {
            return value == null ? 0 : Long.parseLong(value.toString());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static boolean isOfSite(JobDetail job, String siteKey) {
        return siteKey.equals(job.getJobDataMap().getString(ReportJob.SITE_KEY));
    }

    /**
     * Schedules a run of the report of the site, unless a report already runs on the platform, and removes the jobs of
     * the previous runs of the site that ended. The job stores the report, on the processing node.
     *
     * @param workspace the name of the workspace to scan, <code>default</code> or <code>live</code>
     * @return <code>false</code> if a report already runs
     */
    public synchronized boolean start(String siteKey, String workspace) throws SchedulerException {
        if (!findPendingJobs().isEmpty()) {
            return false;
        }
        Scheduler scheduler = scheduler().getScheduler();
        String group = BackgroundJob.getGroupName(ReportJob.class);
        for (JobDetail previous : jobsOfSite(siteKey)) {
            // Another node can have scheduled a run in the meantime, and that run keeps its job.
            if (!PENDING.contains(previous.getJobDataMap().getString(BackgroundJob.JOB_STATUS))) {
                scheduler.deleteJob(previous.getName(), group);
            }
        }
        JobDetail job = BackgroundJob.createJahiaJob("HTML filtering report of " + siteKey, ReportJob.class);
        job.getJobDataMap().put(ReportJob.SITE_KEY, siteKey);
        job.getJobDataMap().put(ReportJob.WORKSPACE, workspace);
        scheduler().scheduleJobNow(job);
        return true;
    }

    /**
     * Removes the stored report of the site and the jobs of its runs, unless a run of the site waits or runs.
     *
     * @return <code>false</code> if a run of the site waits or runs, and nothing was removed
     */
    public synchronized boolean delete(String siteKey) throws RepositoryException, SchedulerException {
        if (findPendingJobs().stream().anyMatch(job -> isOfSite(job, siteKey))) {
            return false;
        }
        deleteJobsOfSite(siteKey);
        ReportStore.delete(siteKey);
        return true;
    }

    private static void deleteJobsOfSite(String siteKey) throws SchedulerException {
        String group = BackgroundJob.getGroupName(ReportJob.class);
        for (JobDetail job : jobsOfSite(siteKey)) {
            scheduler().getScheduler().deleteJob(job.getName(), group);
        }
    }

    /**
     * Reads the job store, which every node of a cluster shares. A job counts until its trigger is gone: it waits for
     * the processing node with the status "added", then runs with the status "executing".
     *
     * @return the report jobs that wait or run, on any site
     */
    private static List<JobDetail> findPendingJobs() throws SchedulerException {
        String group = BackgroundJob.getGroupName(ReportJob.class);
        Scheduler scheduler = scheduler().getScheduler();
        List<JobDetail> pending = new ArrayList<>();
        for (String triggerGroup : scheduler.getTriggerGroupNames()) {
            for (String triggerName : scheduler.getTriggerNames(triggerGroup)) {
                Trigger trigger = scheduler.getTrigger(triggerName, triggerGroup);
                if (trigger == null || !group.equals(trigger.getJobGroup())) {
                    continue;
                }
                JobDetail job = scheduler.getJobDetail(trigger.getJobName(), trigger.getJobGroup());
                if (job != null && PENDING.contains(job.getJobDataMap().getString(BackgroundJob.JOB_STATUS))) {
                    pending.add(job);
                }
            }
        }
        return pending;
    }

    private static List<JobDetail> jobsOfSite(String siteKey) throws SchedulerException {
        List<JobDetail> jobs = new ArrayList<>();
        for (JobDetail job : scheduler().getAllJobs(BackgroundJob.getGroupName(ReportJob.class))) {
            if (job != null && isOfSite(job, siteKey)) {
                jobs.add(job);
            }
        }
        return jobs;
    }

    /**
     * @return the job of the last run of the report of the site, which the job store keeps once the run ends
     */
    private static Optional<JobDetail> findLastJob(String siteKey) throws SchedulerException {
        return jobsOfSite(siteKey).stream().max(Comparator.comparing(ReportService::created));
    }

    /**
     * Scans the site and stores the result. The job calls it on the processing node, one run at a time.
     *
     * @param jobCreated the creation time of the job of the run
     */
    void run(String siteKey, String workspace, Calendar jobCreated) throws RepositoryException, InterruptedException {
        run(siteKey, workspace, jobCreated, JCR_STORE);
    }

    void run(String siteKey, String workspace, Calendar jobCreated, Store store) throws RepositoryException, InterruptedException {
        RUN_LOCK.lockInterruptibly();
        try {
            scanAndStore(siteKey, workspace, jobCreated, store);
        } finally {
            RUN_LOCK.unlock();
        }
    }

    private void scanAndStore(String siteKey, String workspace, Calendar jobCreated, Store store)
            throws RepositoryException, InterruptedException {
        Config current = config;
        int maxItems = maxItems(current);
        long start = System.currentTimeMillis();
        logger.info("Starting the HTML filtering report of the site {} in the workspace {}", siteKey, workspace);
        for (String deletedSite : store.deleteReportsOfDeletedSites()) {
            logger.info("Removed the HTML filtering report of the deleted site {}", deletedSite);
            deleteJobsOfSiteQuietly(deletedSite);
        }
        store.start(siteKey, workspace, jobCreated, maxItems);
        try {
            Policy policy = policyResolver.resolvePolicy(siteKey, workspace);
            if (policy == null) {
                // A report with no item would read as a clean site, while nothing was checked.
                logger.warn("No HTML filtering policy applies to the site {} in the workspace {}, so the report cannot check it",
                        siteKey, workspace);
                store.finish(siteKey, ReportStatus.FAILED, Collections.emptyList());
                return;
            }
            ReportScanner scanner = new ReportScanner(policy, maxItems, batchSize(current), pauseMillis(current));
            scanner.scan(siteKey, workspace, itemCount -> store.progress(siteKey, itemCount));
            store.finish(siteKey, scanner.isLimitReached() ? ReportStatus.LIMIT_REACHED : ReportStatus.DONE, scanner.getItems());
            logger.info("The HTML filtering report of the site {} found {} items in {} ms", siteKey, scanner.getItems().size(),
                    System.currentTimeMillis() - start);
        } catch (RepositoryException | RuntimeException | InterruptedException e) {
            logger.error("The HTML filtering report of the site {} failed on the workspace {}", siteKey, workspace, e);
            try {
                store.finish(siteKey, ReportStatus.FAILED, Collections.emptyList());
            } catch (RepositoryException | RuntimeException storeError) {
                e.addSuppressed(storeError);
            }
            throw e;
        }
    }

    private static void deleteJobsOfSiteQuietly(String siteKey) {
        try {
            deleteJobsOfSite(siteKey);
        } catch (SchedulerException e) {
            logger.warn("Unable to remove the report jobs of the deleted site {}", siteKey, e);
        }
    }

    private static SchedulerService scheduler() {
        return ServicesRegistry.getInstance().getSchedulerService();
    }
}
