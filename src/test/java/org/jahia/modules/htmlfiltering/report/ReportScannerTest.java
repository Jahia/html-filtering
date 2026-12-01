package org.jahia.modules.htmlfiltering.report;

import org.jahia.modules.htmlfiltering.Policy;
import org.jahia.modules.htmlfiltering.PolicySanitizedHtmlResult;
import org.jahia.services.content.JCRNodeWrapper;
import org.jahia.services.content.JCRPropertyWrapper;
import org.junit.Test;

import javax.jcr.RepositoryException;
import org.jahia.services.content.JCRValueWrapper;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class ReportScannerTest {

    @Test
    public void GIVEN_a_multiple_rich_text_property_WHEN_checking_it_THEN_one_item_holds_the_markups_of_every_value() throws RepositoryException {
        Policy policy = mock(Policy.class);
        PolicySanitizedHtmlResult valid = result(Collections.emptySet());
        PolicySanitizedHtmlResult script = result(Set.of("script"));
        PolicySanitizedHtmlResult iframe = result(Set.of("iframe"));
        when(policy.sanitize("<p>valid</p>")).thenReturn(valid);
        when(policy.sanitize("<p>a</p><script></script>")).thenReturn(script);
        when(policy.sanitize("<iframe></iframe>")).thenReturn(iframe);
        JCRNodeWrapper node = node("/sites/a/home/text", true, "<p>valid</p>", "<p>a</p><script></script>", "<iframe></iframe>");

        ReportScanner scanner = new ReportScanner(policy, 10, 100, 0);
        scanner.checkValues(node, "text", "en");

        assertEquals(1, scanner.getItems().size());
        assertEquals(List.of("<script>", "<iframe>"), scanner.getItems().get(0).getMarkups());
        assertEquals("en", scanner.getItems().get(0).getLanguage());
    }

    @Test
    public void GIVEN_a_multiple_rich_text_property_whose_values_pass_WHEN_checking_it_THEN_no_item_is_added() throws RepositoryException {
        Policy policy = mock(Policy.class);
        PolicySanitizedHtmlResult valid = result(Collections.emptySet());
        when(policy.sanitize("<p>a</p>")).thenReturn(valid);
        when(policy.sanitize("<p>b</p>")).thenReturn(valid);

        ReportScanner scanner = new ReportScanner(policy, 10, 100, 0);
        scanner.checkValues(node("/sites/a/home/text", true, "<p>a</p>", "<p>b</p>"), "text", null);

        assertTrue(scanner.getItems().isEmpty());
    }

    private static PolicySanitizedHtmlResult result(Set<String> rejectedTags) {
        PolicySanitizedHtmlResult result = mock(PolicySanitizedHtmlResult.class);
        when(result.getRejectedTags()).thenReturn(rejectedTags);
        when(result.getRejectedAttributesByTag()).thenReturn(Map.of());
        return result;
    }

    private static JCRNodeWrapper node(String path, boolean multiple, String... strings) throws RepositoryException {
        JCRValueWrapper[] values = new JCRValueWrapper[strings.length];
        for (int i = 0; i < strings.length; i++) {
            values[i] = mock(JCRValueWrapper.class);
            when(values[i].getString()).thenReturn(strings[i]);
        }
        JCRPropertyWrapper property = mock(JCRPropertyWrapper.class);
        when(property.isMultiple()).thenReturn(multiple);
        when(property.getValues()).thenReturn(values);
        JCRNodeWrapper node = mock(JCRNodeWrapper.class);
        when(node.hasProperty("text")).thenReturn(true);
        when(node.getProperty("text")).thenReturn(property);
        when(node.getPath()).thenReturn(path);
        return node;
    }
}
