package org.jahia.modules.htmlfiltering.report;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.jahia.api.Constants;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRSessionFactory;
import org.jahia.services.content.JCRSessionWrapper;

import javax.jcr.RepositoryException;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;

/**
 * Stores the last run of the report of each site, in the default workspace under {@value #REPORTS_PATH}.
 * Every node of a cluster reads the same result, whatever node ran the report.
 */
final class ReportStore implements ReportService.Store {

    static final String REPORTS_PATH = "/settings/htmlFilteringReports";

    private static final String REPORTS_TYPE = "jnt:htmlFilteringReports";
    private static final String REPORT_TYPE = "jnt:htmlFilteringReport";
    private static final String STATUS = "status";
    private static final String WORKSPACE = "workspace";
    private static final String STARTED = "started";
    private static final String FINISHED = "finished";
    private static final String JOB_CREATED = "jobCreated";
    private static final String MAX_ITEMS = "maxItems";
    private static final String ITEM_COUNT = "itemCount";
    private static final String ITEMS = "items";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final TypeReference<List<ReportItem>> ITEM_LIST = new TypeReference<>() {
    };


    /**
     * @return the last run of the report of the site, or <code>null</code> if the report never ran on the site
     */
    Report read(String siteKey) throws RepositoryException {
        JCRSessionWrapper session = session();
        String path = REPORTS_PATH + "/" + siteKey;
        if (!session.nodeExists(path)) {
            return null;
        }
        JCRNodeWrapper node = session.getNode(path);
        return new Report(
                ReportStatus.valueOf(node.getProperty(STATUS).getString()),
                node.getProperty(WORKSPACE).getString(),
                node.getProperty(STARTED).getDate(),
                node.hasProperty(FINISHED) ? node.getProperty(FINISHED).getDate() : null,
                node.hasProperty(JOB_CREATED) ? node.getProperty(JOB_CREATED).getDate() : null,
                node.getProperty(MAX_ITEMS).getLong(),
                node.getProperty(ITEM_COUNT).getLong(),
                node.hasProperty(ITEMS) ? parse(node.getProperty(ITEMS).getString()) : Collections.emptyList());
    }

    /**
     * Replaces the last run of the report of the site with a run that starts. Only the job calls it, so a single
     * node of a cluster writes the report.
     */
    public void start(String siteKey, String workspace, Calendar jobCreated, int maxItems) throws RepositoryException {
        JCRSessionWrapper session = session();
        if (!session.nodeExists(REPORTS_PATH)) {
            session.getNode("/settings").addNode("htmlFilteringReports", REPORTS_TYPE);
        }
        JCRNodeWrapper reports = session.getNode(REPORTS_PATH);
        // The node is kept and overwritten: another node of the cluster can still hold it in a session.
        JCRNodeWrapper node = reports.hasNode(siteKey) ? reports.getNode(siteKey) : reports.addNode(siteKey, REPORT_TYPE);
        for (String name : new String[]{FINISHED, ITEMS}) {
            if (node.hasProperty(name)) {
                node.getProperty(name).remove();
            }
        }
        node.setProperty(STATUS, ReportStatus.RUNNING.name());
        node.setProperty(WORKSPACE, workspace);
        node.setProperty(STARTED, Calendar.getInstance());
        node.setProperty(JOB_CREATED, jobCreated);
        node.setProperty(MAX_ITEMS, maxItems);
        node.setProperty(ITEM_COUNT, 0L);
        session.save();
    }

    public void progress(String siteKey, int itemCount) throws RepositoryException {
        JCRSessionWrapper session = session();
        session.getNode(REPORTS_PATH + "/" + siteKey).setProperty(ITEM_COUNT, itemCount);
        session.save();
    }

    public void finish(String siteKey, ReportStatus status, List<ReportItem> items) throws RepositoryException {
        JCRSessionWrapper session = session();
        JCRNodeWrapper node = session.getNode(REPORTS_PATH + "/" + siteKey);
        node.setProperty(STATUS, status.name());
        node.setProperty(FINISHED, Calendar.getInstance());
        // A failed run keeps the count of the items it found before it stopped, as a run ended by a restart does.
        if (status != ReportStatus.FAILED) {
            node.setProperty(ITEM_COUNT, items.size());
        }
        try {
            node.setProperty(ITEMS, MAPPER.writeValueAsString(items));
        } catch (JsonProcessingException e) {
            throw new RepositoryException("Unable to write the items of the HTML filtering report of " + siteKey, e);
        }
        session.save();
    }

    /**
     * Removes the stored report of the site, if any.
     */
    void delete(String siteKey) throws RepositoryException {
        JCRSessionWrapper session = session();
        String path = REPORTS_PATH + "/" + siteKey;
        if (session.nodeExists(path)) {
            session.getNode(path).remove();
            session.save();
        }
    }

    /**
     * Removes the stored reports of the sites that no longer exist, since Jahia tells no module about a site deletion.
     *
     * @return the keys of those sites
     */
    public List<String> deleteReportsOfDeletedSites() throws RepositoryException {
        JCRSessionWrapper session = session();
        List<String> removed = new ArrayList<>();
        if (!session.nodeExists(REPORTS_PATH)) {
            return removed;
        }
        for (JCRNodeWrapper report : session.getNode(REPORTS_PATH).getNodes()) {
            if (!session.nodeExists("/sites/" + report.getName())) {
                removed.add(report.getName());
                report.remove();
            }
        }
        if (!removed.isEmpty()) {
            session.save();
        }
        return removed;
    }

    /**
     * @return the creation time of the site, in milliseconds, or 0 if the site does not exist
     */
    long siteCreated(String siteKey) throws RepositoryException {
        JCRSessionWrapper session = session();
        String path = "/sites/" + siteKey;
        return session.nodeExists(path) && session.getNode(path).hasProperty(Constants.JCR_CREATED)
                ? session.getNode(path).getProperty(Constants.JCR_CREATED).getDate().getTimeInMillis() : 0;
    }

    private static List<ReportItem> parse(String json) throws RepositoryException {
        try {
            return MAPPER.readValue(json, ITEM_LIST);
        } catch (JsonProcessingException e) {
            throw new RepositoryException("Unable to read the items of an HTML filtering report", e);
        }
    }

    private static JCRSessionWrapper session() throws RepositoryException {
        return JCRSessionFactory.getInstance().getCurrentSystemSession(Constants.EDIT_WORKSPACE, null, null);
    }
}
