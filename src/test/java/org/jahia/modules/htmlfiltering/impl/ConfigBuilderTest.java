package org.jahia.modules.htmlfiltering.impl;

import junitparams.JUnitParamsRunner;
import junitparams.Parameters;
import org.apache.commons.lang3.StringUtils;
import org.jahia.modules.htmlfiltering.Policy;
import org.jahia.modules.htmlfiltering.Strategy;
import org.jahia.modules.htmlfiltering.impl.config.Config;
import org.jahia.modules.htmlfiltering.model.ConfigModel;
import org.jahia.modules.htmlfiltering.model.PolicyModel;
import org.jahia.modules.htmlfiltering.model.RuleSetModel;
import org.jahia.modules.htmlfiltering.model.validation.constraints.FormatRequiresAttributes;
import org.jahia.modules.htmlfiltering.model.validation.constraints.RequiresTagsOrAttributes;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.osgi.service.cm.ConfigurationException;

import javax.validation.constraints.NotEmpty;
import javax.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.Map;

import static org.jahia.modules.htmlfiltering.impl.ConfigBuilder.buildFromModel;
import static org.jahia.modules.htmlfiltering.impl.TestHelper.assertContainsExactValidationError;
import static org.jahia.modules.htmlfiltering.impl.TestHelper.assertContainsValidationError;
import static org.jahia.modules.htmlfiltering.impl.TestHelper.buildElement;
import static org.jahia.modules.htmlfiltering.impl.TestHelper.of;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/**
 * Unit test class for testing the ConfigBuilder functionality, i.e. {@link ConfigBuilder#build(Dictionary)}, to ensure expected behavior
 * during policy creation under various scenarios.
 * <p>Note: It does <b>not</b> test the actual HTML filtering functionality, that should be done in {@link PolicyImplTest}.</p>
 */
@RunWith(JUnitParamsRunner.class)
public class ConfigBuilderTest {

    //--------------------------------
    // validate fields of ConfigModel
    //--------------------------------

    @Test
    public void GIVEN_a_minimal_config_WHEN_building_THEN_success() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();

        Config config = buildFromModel(configModel);

        assertNotNull(config);
    }

    @Test
    public void GIVEN_a_config_without_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.setEditWorkspace(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace", NotNull.class);
    }

    @Test
    public void GIVEN_a_config_without_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.setLiveWorkspace(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace", NotNull.class);
    }

    @Test
    @Parameters({
            "",
            "  ",
    })
    public void GIVEN_blank_format_definition_pattern_WHEN_building_THEN_validation_error(String regex) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        Map<String, String> formatDefinitions = new HashMap<>();
        formatDefinitions.put("MY_FORMAT", regex);
        configModel.setFormatDefinitions(formatDefinitions);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "formatDefinitions", "the value for the format definition of 'MY_FORMAT' must not be blank");
    }

    @Test
    @Parameters({
            "*",
            "(.",
            "abc\\i123",
    })
    public void GIVEN_invalid_format_definition_pattern_WHEN_building_THEN_validation_error(String regex) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        Map<String, String> formatDefinitions = new HashMap<>();
        formatDefinitions.put("MY_FORMAT", regex);
        configModel.setFormatDefinitions(formatDefinitions);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "formatDefinitions", "the value for the format definition of 'MY_FORMAT' must be a valid regular expression");
    }

    @Test
    @Parameters({
            "UNDEFINED_FORMAT",
            "sample",
            "Foo",
    })
    public void GIVEN_a_format_not_defined_in_format_definition_WHEN_building_THEN_validation_error(String formatName) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        Map<String, String> formatDefinitions = new HashMap<>();
        formatDefinitions.put("MY_FORMAT", "\\w*");
        configModel.setFormatDefinitions(formatDefinitions);
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setFormat(formatName);
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of("id"));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements.[0].format", "Format '" + formatName + "' not defined under 'formatDefinitions'");
    }

    //--------------------------------
    // validate fields of PolicyModel
    //--------------------------------

    @Test
    public void GIVEN_a_null_strategy_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setStrategy(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.strategy", NotNull.class);
    }

    @Test
    public void GIVEN_a_null_strategy_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setStrategy(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.strategy", NotNull.class);
    }


    @Test
    @Parameters({
            "REJECT, REJECT",
            "SANITIZE, SANITIZE",
    })
    public void GIVEN_the_edit_workspace_with_a_specific_strategy_WHEN_building_THEN_the_strategy_matches(PolicyModel.PolicyStrategy strategyModel, Strategy expectedStrategy) throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setStrategy(strategyModel);


        Config config = buildFromModel(configModel);
        Policy policy = config.getEditWorkspacePolicy();

        assertEquals(expectedStrategy, policy.getStrategy());
    }

    @Test
    @Parameters({
            "REJECT, REJECT",
            "SANITIZE, SANITIZE",
    })
    public void GIVEN_the_live_workspace_with_a_specific_strategy_WHEN_building_THEN_the_strategy_matches(PolicyModel.PolicyStrategy strategyModel, Strategy expectedStrategy) throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setStrategy(strategyModel);

        Config config = buildFromModel(configModel);
        Policy policy = config.getLiveWorkspacePolicy();

        assertEquals(expectedStrategy, policy.getStrategy());
    }

    @Test
    public void GIVEN_a_null_process_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setProcess(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.process", NotEmpty.class);
    }

    @Test
    public void GIVEN_a_null_process_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setProcess(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.process", NotEmpty.class);
    }

    @Test
    public void GIVEN_an_empty_process_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setProcess(of());

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.process", NotEmpty.class);
    }

    @Test
    public void GIVEN_an_empty_process_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setProcess(of());

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.process", NotEmpty.class);
    }

    @Test
    public void GIVEN_a_null_allowedRuleSet_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setAllowedRuleSet(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet", NotNull.class);
    }

    @Test
    public void GIVEN_a_null_allowedRuleSet_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setAllowedRuleSet(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.allowedRuleSet", NotNull.class);
    }


    @Test
    @Parameters({
            "",
            "    ",
            "foo.bar.more",
            "  foo  .  bar .   more",
            "foo.bar.even.more",
    })
    public void GIVEN_an_invalid_process_entry_in_edit_workspace_WHEN_building_THEN_validation_error(String invalidProcessEntry) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setProcess(of(invalidProcessEntry));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.process[0].<list element>", "must be in format 'nodeType', 'nodeType.*', or 'nodeType.property'");
    }

    @Test
    @Parameters({
            "",
            "    ",
            "foo.bar.more",
            "  foo  .  bar .   more",
            "foo.bar.even.more",
    })
    public void GIVEN_an_invalid_process_entry_in_live_workspace_WHEN_building_THEN_validation_error(String invalidProcessEntry) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setProcess(of(invalidProcessEntry));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.process[0].<list element>", "must be in format 'nodeType', 'nodeType.*', or 'nodeType.property'");
    }

    @Test
    @Parameters({
            "",
            "    ",
            "foo.bar.more",
            "  foo  .  bar .   more",
            "foo.bar.even.more",
    })
    public void GIVEN_an_invalid_skip_entry_in_edit_workspace_WHEN_building_THEN_validation_error(String invalidProcessEntry) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setSkip(of(invalidProcessEntry));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.skip[0].<list element>", "must be in format 'nodeType', 'nodeType.*', or 'nodeType.property'");
    }

    @Test
    @Parameters({
            "",
            "    ",
            "foo.bar.more",
            "  foo  .  bar .   more",
            "foo.bar.even.more",
    })
    public void GIVEN_an_invalid_skip_entry_in_live_workspace_WHEN_building_THEN_validation_error(String invalidProcessEntry) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setSkip(of(invalidProcessEntry));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.skip[0].<list element>", "must be in format 'nodeType', 'nodeType.*', or 'nodeType.property'");
    }

    @Test
    public void GIVEN_a_process_entry_that_overrides_a_wildcard_in_edit_workspace_WHEN_building_THEN_only_wildcard_is_kept() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setProcess(of("foo.*", "foo.bar"));

        Config config = buildFromModel(configModel);
        PolicyImpl policy = (PolicyImpl) config.getEditWorkspacePolicy();

        assertEquals(1, policy.propsToProcessByNodeType.size());
        assertTrue(policy.propsToProcessByNodeType.containsKey("foo"));
        assertNull(policy.propsToProcessByNodeType.get("foo"));
    }

    @Test
    public void GIVEN_a_process_entry_that_overrides_a_wildcard_in_live_workspace_WHEN_building_THEN_only_wildcard_is_kept() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setProcess(of("foo.*", "foo.bar"));

        Config config = buildFromModel(configModel);
        PolicyImpl policy = (PolicyImpl) config.getLiveWorkspacePolicy();

        assertEquals(1, policy.propsToProcessByNodeType.size());
        assertTrue(policy.propsToProcessByNodeType.containsKey("foo"));
        assertNull(policy.propsToProcessByNodeType.get("foo"));
    }

    @Test
    public void GIVEN_a_wildcard_process_entry_that_overrides_an_existing_entry_in_edit_workspace_WHEN_building_THEN_only_wildcard_is_kept() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setProcess(of("foo.bar", "foo.*"));

        Config config = buildFromModel(configModel);
        PolicyImpl policy = (PolicyImpl) config.getEditWorkspacePolicy();

        assertEquals(1, policy.propsToProcessByNodeType.size());
        assertTrue(policy.propsToProcessByNodeType.containsKey("foo"));
        assertNull(policy.propsToProcessByNodeType.get("foo"));
    }

    @Test
    public void GIVEN_a_skip_entry_with_wildcard_that_overrides_one_with_a_prop_in_edit_workspace_WHEN_building_THEN_only_wildcard_is_kept() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setSkip(of("foo.*", "foo.bar"));

        Config config = buildFromModel(configModel);
        PolicyImpl policy = (PolicyImpl) config.getEditWorkspacePolicy();

        assertEquals(1, policy.propsToSkipByNodeType.size());
        assertTrue(policy.propsToSkipByNodeType.containsKey("foo"));
        assertNull(policy.propsToSkipByNodeType.get("foo"));
    }

    @Test
    public void GIVEN_a_skip_entry_with_wildcard_that_overrides_one_with_a_prop_in_live_workspace_WHEN_building_THEN_only_wildcard_is_kept() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().setSkip(of("foo.*", "foo.bar"));

        Config config = buildFromModel(configModel);
        PolicyImpl policy = (PolicyImpl) config.getLiveWorkspacePolicy();

        assertEquals(1, policy.propsToSkipByNodeType.size());
        assertTrue(policy.propsToSkipByNodeType.containsKey("foo"));
        assertNull(policy.propsToSkipByNodeType.get("foo"));
    }

    @Test
    public void GIVEN_a_mix_of_process_and_skip_entries_in_edit_workspace_WHEN_building_THEN_propsByNodeType_maps_are_populated_correctly() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setProcess(of("nt:base.jcr:description", "myNt:myOtherNode.myFirstProp", "myNt:myOtherNode.mySecondProp", "myOtherNt:myMixin.*", "foo"));
        configModel.getEditWorkspace().setSkip(of("myNt:myNode.propToSkip", "bar", "myNt:foo.*"));

        Config config = buildFromModel(configModel);
        PolicyImpl policy = (PolicyImpl) config.getEditWorkspacePolicy();

        assertEquals(4, policy.propsToProcessByNodeType.size());
        assertEquals(TestHelper.setOf("jcr:description"), policy.propsToProcessByNodeType.get("nt:base"));
        assertEquals(TestHelper.setOf("myFirstProp", "mySecondProp"), policy.propsToProcessByNodeType.get("myNt:myOtherNode"));
        assertNull(policy.propsToProcessByNodeType.get("myOtherNt:myMixin"));
        assertNull(policy.propsToProcessByNodeType.get("foo"));
        assertEquals(3, policy.propsToSkipByNodeType.size());
        assertEquals(TestHelper.setOf("propToSkip"), policy.propsToSkipByNodeType.get("myNt:myNode"));
        assertNull(policy.propsToSkipByNodeType.get("bar"));
        assertNull(policy.propsToSkipByNodeType.get("myNt:foo"));
    }

    @Test
    public void GIVEN_a_mix_of_process_and_skip_entries_in_live_workspace_WHEN_building_THEN_propsByNodeType_maps_are_populated_correctly() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().setProcess(of("nt:base.jcr:description", "myNt:myOtherNode.myFirstProp", "myNt:myOtherNode.mySecondProp", "myOtherNt:myMixin.*", "foo"));
        configModel.getEditWorkspace().setSkip(of("myNt:myNode.propToSkip", "bar", "myNt:foo.*"));

        Config config = buildFromModel(configModel);
        PolicyImpl policy = (PolicyImpl) config.getEditWorkspacePolicy();

        assertEquals(4, policy.propsToProcessByNodeType.size());
        assertEquals(TestHelper.setOf("jcr:description"), policy.propsToProcessByNodeType.get("nt:base"));
        assertEquals(TestHelper.setOf("myFirstProp", "mySecondProp"), policy.propsToProcessByNodeType.get("myNt:myOtherNode"));
        assertNull(policy.propsToProcessByNodeType.get("myOtherNt:myMixin"));
        assertNull(policy.propsToProcessByNodeType.get("foo"));
        assertEquals(3, policy.propsToSkipByNodeType.size());
        assertEquals(TestHelper.setOf("propToSkip"), policy.propsToSkipByNodeType.get("myNt:myNode"));
        assertNull(policy.propsToSkipByNodeType.get("bar"));
        assertNull(policy.propsToSkipByNodeType.get("myNt:foo"));
    }

    //--------------------------------
    // validate fields of RuleSetModel
    //--------------------------------

    @Test
    public void GIVEN_null_elements_in_allowedRuleSet_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().setElements(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements", NotEmpty.class);
    }

    @Test
    public void GIVEN_null_elements_in_allowedRuleSet_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().getAllowedRuleSet().setElements(null);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.allowedRuleSet.elements", NotEmpty.class);
    }

    @Test
    public void GIVEN_empty_elements_in_allowedRuleSet_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().setElements(of());

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements", NotEmpty.class);
    }

    @Test
    public void GIVEN_empty_elements_in_allowedRuleSet_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().getAllowedRuleSet().setElements(of());

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.allowedRuleSet.elements", NotEmpty.class);
    }

    //--------------------------------
    // validate fields of ElementModel
    //--------------------------------

    @Test
    public void GIVEN_element_without_attributes_and_tags_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setTags(Collections.emptyList()); // no tags
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(Collections.emptyList()); // no attributes

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements[0]", RequiresTagsOrAttributes.class);
    }

    @Test
    public void GIVEN_element_without_attributes_and_tags_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setTags(Collections.emptyList()); // no tags
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(Collections.emptyList()); // no attributes

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.allowedRuleSet.elements[0]", RequiresTagsOrAttributes.class);
    }

    @Test
    public void GIVEN_element_with_tags_and_format_but_no_attributes_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        Map<String, String> formatDefinitions = new HashMap<>();
        formatDefinitions.put("MY_FORMAT", "[a-z]*");
        configModel.setFormatDefinitions(formatDefinitions);
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setFormat("MY_FORMAT");
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(Collections.emptyList());
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setTags(of("h1", "p"));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements[0]", FormatRequiresAttributes.class);
    }

    @Test
    public void GIVEN_element_with_tags_and_format_but_no_attributes_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        Map<String, String> formatDefinitions = new HashMap<>();
        formatDefinitions.put("MY_FORMAT", "[a-z]*");
        configModel.setFormatDefinitions(formatDefinitions);
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setFormat("MY_FORMAT");
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(Collections.emptyList());
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setTags(of("h1", "p"));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.allowedRuleSet.elements[0]", FormatRequiresAttributes.class);
    }

    @Test
    public void GIVEN_undefined_format_in_edit_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of("id"));
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setFormat("UNDEFINED_FORMAT");


        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements.[0].format", "Format 'UNDEFINED_FORMAT' not defined under 'formatDefinitions'");
    }

    @Test
    public void GIVEN_undefined_format_in_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of("id"));
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setFormat("UNDEFINED_FORMAT");

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.allowedRuleSet.elements.[0].format", "Format 'UNDEFINED_FORMAT' not defined under 'formatDefinitions'");
    }

    //-----------------
    // attribute names
    //-----------------

    @Test
    @Parameters({
            "id",
            "data-*",
            "DATA-*",
            "aria-*",
            "data-chart-*",
            "data_x-*",
            "h5-*",
    })
    public void GIVEN_an_attribute_name_or_prefix_WHEN_building_THEN_success(String attribute) throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of(attribute));

        assertNotNull(buildFromModel(configModel));
    }

    @Test
    @Parameters({
            "*",
            "*-*",
            "-*",
            "data*",
            "da*ta",
            "data-*-id",
            // a prefix holds only letters, digits, '-' and '_', and starts with a letter:
            "ng:-*",
            "my attr-*",
            "1x-*",
    })
    public void GIVEN_an_attribute_with_a_misplaced_wildcard_WHEN_building_THEN_validation_error(String attribute) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of(attribute));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements.[0].attributes",
                "Attribute '" + attribute + "' is not valid: '*' is allowed only at the end of a prefix that starts with a letter and holds up to 127 letters, digits, '-' and '_', such as 'data-*'");
    }

    @Test
    public void GIVEN_prefixes_of_127_and_128_characters_WHEN_building_THEN_only_the_first_is_accepted() throws ConfigurationException {
        String longestPrefix = "a" + StringUtils.repeat('b', 125) + "-*";
        String tooLongPrefix = "a" + StringUtils.repeat('b', 126) + "-*";
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of(longestPrefix));
        assertNotNull(buildFromModel(configModel));
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of(tooLongPrefix));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements.[0].attributes",
                "Attribute '" + tooLongPrefix + "' is not valid: '*' is allowed only at the end of a prefix that starts with a letter and holds up to 127 letters, digits, '-' and '_', such as 'data-*'");
    }

    @Test
    public void GIVEN_a_blank_attribute_name_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of("class", " "));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements.[0].attributes",
                "Attribute names cannot be empty");
    }

    @Test
    @Parameters({
            "",
            "null",
    })
    public void GIVEN_an_empty_attribute_name_WHEN_building_THEN_validation_error(String attribute) {
        String name = "null".equals(attribute) ? null : attribute;
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getEditWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of("class", name));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "editWorkspace.allowedRuleSet.elements.[0].attributes",
                "Attribute names cannot be empty");
    }

    @Test
    public void GIVEN_a_bare_wildcard_in_the_disallowed_rule_set_of_the_live_workspace_WHEN_building_THEN_validation_error() {
        ConfigModel configModel = TestHelper.buildConfigModel();
        RuleSetModel disallowedRuleSet = new RuleSetModel();
        disallowedRuleSet.setElements(of(buildElement(null, of("*"), null)));
        configModel.getLiveWorkspace().setDisallowedRuleSet(disallowedRuleSet);

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.disallowedRuleSet.elements.[0].attributes",
                "Attribute '*' is not valid: '*' is allowed only at the end of a prefix that starts with a letter and holds up to 127 letters, digits, '-' and '_', such as 'data-*'");
    }

    @Test
    @Parameters({
            "data-hx-get",
            "DATA-HX-POST",
            "data-hx-*",
    })
    public void GIVEN_an_allowed_htmx_data_attribute_WHEN_building_THEN_validation_error(String attribute) {
        ConfigModel configModel = TestHelper.buildConfigModel();
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().get(0).setAttributes(of("class", attribute));

        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertContainsExactValidationError(exception, "liveWorkspace.allowedRuleSet.elements.[0].attributes",
                "Attribute '" + attribute + "' cannot be allowed: html-filtering always removes the data-hx-* attributes of htmx");
    }

    @Test
    public void GIVEN_a_disallowed_htmx_data_attribute_WHEN_building_THEN_success() throws ConfigurationException {
        ConfigModel configModel = TestHelper.buildConfigModel();
        RuleSetModel disallowedRuleSet = new RuleSetModel();
        disallowedRuleSet.setElements(of(buildElement(null, of("data-hx-*"), null)));
        configModel.getEditWorkspace().setDisallowedRuleSet(disallowedRuleSet);

        assertNotNull(buildFromModel(configModel));
    }

    //---------------------
    // complete validation
    //---------------------

    @Test
    public void GIVEN_a_configuration_with_multiple_errors_WHEN_building_THEN_validation_errors() {
        ConfigModel configModel = new ConfigModel();
        configModel.setFormatDefinitions(new HashMap<>());
        configModel.getFormatDefinitions().put("SAMPLE_FORMAT", "[a-z]*");
        configModel.getFormatDefinitions().put("INVALID_FORMAT", "(*"); // invalid
        configModel.setEditWorkspace(null); // invalid
        configModel.setLiveWorkspace(new PolicyModel());
        configModel.getLiveWorkspace().setStrategy(null); // invalid
        configModel.getLiveWorkspace().setProcess(null); // invalid
        configModel.getLiveWorkspace().setAllowedRuleSet(new RuleSetModel());
        configModel.getLiveWorkspace().getAllowedRuleSet().setElements(new ArrayList<>());
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().add(buildElement(of("p", "h3"), null, null));
        configModel.getLiveWorkspace().getAllowedRuleSet().getElements().add(buildElement(of("h6"), null, "SAMPLE_FORMAT")); // invalid


        ValidationConfigurationException exception = assertThrows(ValidationConfigurationException.class, () -> buildFromModel(configModel));

        assertEquals(5, exception.getViolations().size());
        assertContainsValidationError(exception, "formatDefinitions", "the value for the format definition of 'INVALID_FORMAT' must be a valid regular expression");
        assertContainsValidationError(exception, "editWorkspace", NotNull.class);
        assertContainsValidationError(exception, "liveWorkspace.strategy", NotNull.class);
        assertContainsValidationError(exception, "liveWorkspace.process", NotEmpty.class);
        assertContainsValidationError(exception, "liveWorkspace.allowedRuleSet.elements[1]", FormatRequiresAttributes.class);
    }
}