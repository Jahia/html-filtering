import {executeGroovy} from '@jahia/cypress';
import {dump, load} from 'js-yaml';
import {join} from 'path';
import {v4 as uuidv4} from 'uuid';

const configProvisioningDelayMs = 3000;

// Wait for the configuration to be applied
const waitForConfigProvisioning = () => {
    cy.log('Waiting for configuration provisioning...');
    // eslint-disable-next-line cypress/no-unnecessary-waiting
    cy.wait(configProvisioningDelayMs);
};

export const installConfig = configFilePath => {
    return cy.runProvisioningScript(
        {
            script: {fileContent: `- installConfiguration: "${configFilePath}"`, fileName: `${configFilePath}`, type: 'application/yaml'},
            files: [{fileName: `${configFilePath}`, type: 'text/plain'}]
        }).then(() => waitForConfigProvisioning());
};

export const removeGlobalCustomConfig = () => {
    executeGroovy('groovy/removeConfig.groovy', {PID: 'org.jahia.modules.htmlfiltering.global.custom', IDENTIFIER: ''});
    waitForConfigProvisioning();
};

/**
 * Installs the rules of the global default configuration, as the module deployed it, as the global custom configuration
 * with the given strategies. The global default configuration uses the DISABLED strategy, so a spec that tests its
 * rules on a save installs them with a strategy that validates or sanitizes.
 * @param editStrategy - strategy of the edit workspace
 * @param liveStrategy - strategy of the live workspace
 */
export const installGlobalDefaultRules = (editStrategy: 'REJECT' | 'SANITIZE' = 'REJECT', liveStrategy: 'REJECT' | 'SANITIZE' = 'SANITIZE') => {
    removeGlobalCustomConfig();
    // Use cy.executeGroovy, which yields the result of the script, unlike the executeGroovy function
    cy.executeGroovy('groovy/installGlobalDefaultRules.groovy', {EDIT_STRATEGY: editStrategy, LIVE_STRATEGY: liveStrategy}).then(result => {
        expect(result, 'the global default rules are installed as the global custom configuration').to.equal('.installed');
    });
    waitForConfigProvisioning();
    expectGlobalCustomStrategies(editStrategy, liveStrategy);
};

// Retries, since the module may load the configuration after the provisioning delay
const expectGlobalCustomStrategies = (editStrategy: string, liveStrategy: string, attempts = 5) => {
    cy.executeGroovy('groovy/assertGlobalCustomStrategies.groovy', {EDIT_STRATEGY: editStrategy, LIVE_STRATEGY: liveStrategy}).then(result => {
        if (result !== '.installed' && attempts > 1) {
            // eslint-disable-next-line cypress/no-unnecessary-waiting
            cy.wait(2000);
            expectGlobalCustomStrategies(editStrategy, liveStrategy, attempts - 1);
        } else {
            expect(result, 'the module resolves the strategies of the global custom configuration').to.equal('.installed');
        }
    });
};

export const removeSiteConfig = siteKey => {
    executeGroovy('groovy/removeConfig.groovy', {PID: 'org.jahia.modules.htmlfiltering.site', IDENTIFIER: siteKey});
    waitForConfigProvisioning();
};

/**
 * Reads a configuration file from the fixtures folder and parses it as YAML.
 * @param pathName - path to the configuration file to read (relative to the fixtures folder)
 * @returns The parsed configuration data
 * @example
 *      readYAMLConfig('configs/configurationStrategy/org.jahia.modules.htmlfiltering.global.custom.yml').then(data => {
 *           data.htmlFiltering.editWorkspace.strategy = 'REJECT';
 *           installYAMLConfig('org.jahia.modules.htmlfiltering.global.custom.yml', data);
 *       });
 */
export const readYAMLConfig = (pathName: string) => {
    return cy.fixture(pathName).then(str => {
        cy.wrap(load(str)).then(data => {
            return data;
        });
    });
};

/**
 * Saves the provided configuration data to a file in the `cypress/download` folder
 * and installs it using the `installConfig` function.
 * @param name - file name to save the configuration as
 * @param data - configuration data to save
 * @returns Cypress chainable that installs the configuration
 * @example
 *      readYAMLConfig('configs/configurationStrategy/org.jahia.modules.htmlfiltering.global.custom.yml').then(data => {
 *           data.htmlFiltering.editWorkspace.strategy = 'REJECT';
 *           installYAMLConfig('org.jahia.modules.htmlfiltering.global.custom.yml', data);
 *       });
 * @note uses 'downloads' folder since it is being cleaned up automatically (when trashAssetsBeforeRuns: true)
 */
export const installYAMLConfig = (name: string, data: object) => {
    // Dump YAML object to string
    const yamlContent = dump(data);
    // Use random uuid to avoid files caching issues
    const myuuid = uuidv4();
    // Path relative to the /tests folder
    const filePath = join('cypress/downloads', myuuid, name);
    cy.writeFile(filePath, yamlContent);
    // Path relative to the fixtures folder
    return installConfig(join('../downloads', myuuid, name));
};
