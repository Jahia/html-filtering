package org.jahia.modules.htmlfiltering.report;

/**
 * The state of the last run of the report of a site.
 */
public enum ReportStatus {
    /**
     * The report waits for the processing node or runs. A running report holds its item count, and no item yet.
     */
    RUNNING,
    /**
     * The report scanned the whole site.
     */
    DONE,
    /**
     * The report stopped once it found the maximum number of items.
     */
    LIMIT_REACHED,
    /**
     * The report stopped on an error, which the log of the processing node holds, or it ended without storing its end,
     * for example on a restart of the processing node.
     */
    FAILED
}
