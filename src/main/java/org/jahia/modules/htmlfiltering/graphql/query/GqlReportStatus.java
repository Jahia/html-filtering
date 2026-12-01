package org.jahia.modules.htmlfiltering.graphql.query;

import graphql.annotations.annotationTypes.GraphQLDescription;
import graphql.annotations.annotationTypes.GraphQLName;
import org.jahia.modules.htmlfiltering.report.ReportStatus;

@GraphQLName("HTMLFilteringReportStatus")
@GraphQLDescription("The state of the last run of the HTML filtering report of a site")
public enum GqlReportStatus {
    @GraphQLDescription("The report waits for the processing node or runs")
    RUNNING,
    @GraphQLDescription("The report scanned the whole site")
    DONE,
    @GraphQLDescription("The report stopped once it found the maximum number of items")
    LIMIT_REACHED,
    @GraphQLDescription("The report stopped on an error, or ended without storing its end")
    FAILED;

    static GqlReportStatus of(ReportStatus status) {
        switch (status) {
            case RUNNING:
                return RUNNING;
            case DONE:
                return DONE;
            case LIMIT_REACHED:
                return LIMIT_REACHED;
            case FAILED:
                return FAILED;
            default:
                throw new IllegalArgumentException("Unknown report status " + status);
        }
    }
}
