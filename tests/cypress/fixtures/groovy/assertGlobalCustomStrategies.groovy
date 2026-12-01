import org.jahia.osgi.BundleUtils

// Fails (the provisioning result is then '.failed') when a site without a site configuration does not resolve the
// expected strategies, which means that the module did not load the global custom configuration
def policyResolver = BundleUtils.getOsgiService("org.jahia.modules.htmlfiltering.PolicyResolver", null)
if (policyResolver == null) {
    throw new IllegalStateException("The html-filtering policy resolver is not available")
}
["default": "EDIT_STRATEGY", "live": "LIVE_STRATEGY"].each { workspace, strategy ->
    def policy = policyResolver.resolvePolicy("siteWithoutHtmlFilteringConfiguration", workspace)
    if (policy == null || policy.getStrategy().name() != strategy) {
        throw new IllegalStateException("The workspace " + workspace + " does not resolve the strategy " + strategy)
    }
}
log.info("The module resolves the strategies of the global custom configuration")
