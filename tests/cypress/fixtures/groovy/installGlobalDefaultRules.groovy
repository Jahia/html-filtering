import org.jahia.osgi.BundleUtils
import org.jahia.services.modulemanager.spi.Config
import org.jahia.services.modulemanager.spi.ConfigService

// Copies the rules of the global default configuration, as the module deployed it, to the global custom configuration,
// with the strategies given by the test, since the global default configuration neither validates nor sanitizes
def prefix = "htmlFiltering."
ConfigService configService = BundleUtils.getOsgiService(ConfigService.class, null)
Config defaultConfig = configService.getConfig("org.jahia.modules.htmlfiltering.global.default")
Config customConfig = configService.getConfig("org.jahia.modules.htmlfiltering.global.custom")

// the raw properties are the flattened YAML keys, such as htmlFiltering.editWorkspace.process[0]
Map<String, String> properties = customConfig.getRawProperties()
properties.keySet().removeIf { it.startsWith(prefix) }
defaultConfig.getRawProperties().each { key, value ->
    if (key.startsWith(prefix)) {
        properties.put(key, value)
    }
}
if (properties.isEmpty()) {
    throw new IllegalStateException("The global default configuration has no html-filtering property")
}
properties.put(prefix + "editWorkspace.strategy", "EDIT_STRATEGY")
properties.put(prefix + "liveWorkspace.strategy", "LIVE_STRATEGY")
customConfig.setFormat("YAML")
configService.storeConfig(customConfig)
log.info("Installed the global default rules as the global custom configuration, with EDIT_STRATEGY in editWorkspace and LIVE_STRATEGY in liveWorkspace")
