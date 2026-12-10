import org.jahia.registries.ServicesRegistry
import org.jahia.services.content.JCRCallback
import org.jahia.services.content.JCRSessionWrapper
import org.jahia.services.content.JCRTemplate

JCRTemplate.getInstance().doExecuteWithSystemSession({ JCRSessionWrapper session ->
    String path = "/settings/htmlFilteringReports/SITE_KEY"
    if (session.nodeExists(path)) {
        session.getNode(path).remove()
        session.save()
    }
    return null
} as JCRCallback)

// The last job of the site tells the state of its report, so it goes with the report.
def scheduler = ServicesRegistry.getInstance().getSchedulerService().getScheduler()
scheduler.getJobNames("ReportJob").each { name ->
    def job = scheduler.getJobDetail(name, "ReportJob")
    if (job != null && job.getJobDataMap().getString("htmlFilteringSiteKey") == "SITE_KEY") {
        scheduler.deleteJob(name, "ReportJob")
    }
}
