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
