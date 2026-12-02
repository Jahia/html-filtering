package org.jahia.modules.htmlfiltering.impl;

import junitparams.JUnitParamsRunner;
import junitparams.Parameters;
import org.apache.commons.lang3.StringUtils;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.HtmlSanitizer;
import org.owasp.html.PolicyFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.jahia.modules.htmlfiltering.impl.TestHelper.of;
import static org.jahia.modules.htmlfiltering.impl.TestHelper.setOf;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(JUnitParamsRunner.class)
public class PrefixAwarePolicyFactoryTest {

    private final List<Set<String>> builtWith = new ArrayList<>();

    private PrefixAwarePolicyFactory factory(Set<String> prefixes) {
        return new PrefixAwarePolicyFactory(prefixes, prefixedNames -> {
            builtWith.add(prefixedNames);
            return new HtmlPolicyBuilder().toFactory();
        });
    }

    @Test
    public void GIVEN_a_new_factory_WHEN_created_THEN_the_exact_names_factory_is_built_once() {
        factory(setOf("data-"));

        assertEquals(of(Collections.emptySet()), builtWith);
    }

    @Test
    @Parameters({
            // no prefix in the HTML:
            "<p class=\"c\">text</p>",
            // the prefix in the text only:
            "<p>see data-id</p>",
            // the data-hx-* attributes of htmx only:
            "<p data-hx-get=\"/a\">text</p>",
    })
    public void GIVEN_html_without_a_prefixed_attribute_WHEN_resolving_THEN_the_exact_names_factory_is_used(String html) {
        PrefixAwarePolicyFactory factory = factory(setOf("data-"));
        PolicyFactory exactNamesFactory = factory.forHtml("");

        assertSame(exactNamesFactory, factory.forHtml(html));
        assertEquals(1, builtWith.size());
    }

    @Test
    public void GIVEN_no_prefix_rule_WHEN_resolving_html_with_data_attributes_THEN_the_exact_names_factory_is_used() {
        PrefixAwarePolicyFactory factory = factory(Collections.emptySet());
        PolicyFactory exactNamesFactory = factory.forHtml("");

        assertSame(exactNamesFactory, factory.forHtml("<p data-id=\"1\">text</p>"));
        assertEquals(1, builtWith.size());
    }

    @Test
    public void GIVEN_html_with_prefixed_attributes_WHEN_resolving_THEN_a_factory_is_built_with_their_names() {
        PrefixAwarePolicyFactory factory = factory(setOf("data-", "aria-"));
        PolicyFactory exactNamesFactory = factory.forHtml("");

        PolicyFactory resolved = factory.forHtml("<div DATA-ID=\"1\" class=\"c\"><p aria-label=\"a\" data-hx-get=\"/a\" datax=\"2\">text</p></div>");

        assertNotSame(exactNamesFactory, resolved);
        assertEquals(of(Collections.emptySet(), setOf("data-id", "aria-label")), builtWith);
    }

    @Test
    public void GIVEN_known_names_WHEN_resolving_html_with_some_of_them_THEN_the_known_names_factory_is_reused() {
        PrefixAwarePolicyFactory factory = factory(setOf("data-"));
        PolicyFactory knownNamesFactory = factory.forHtml("<p data-a=\"1\" data-b=\"2\">text</p>");

        PolicyFactory resolved = factory.forHtml("<p data-b=\"3\">text</p>");

        assertSame(knownNamesFactory, resolved);
        assertEquals(2, builtWith.size());
    }

    @Test
    public void GIVEN_known_names_WHEN_resolving_html_with_a_new_name_THEN_the_factory_is_built_with_every_name() {
        PrefixAwarePolicyFactory factory = factory(setOf("data-"));
        factory.forHtml("<p data-a=\"1\">text</p>");

        factory.forHtml("<p data-b=\"2\">text</p>");

        assertEquals(of(Collections.emptySet(), setOf("data-a"), setOf("data-a", "data-b")), builtWith);
    }

    @Test
    public void GIVEN_the_maximum_of_known_names_WHEN_resolving_html_with_a_new_name_THEN_the_factory_is_built_with_its_names_only() {
        PrefixAwarePolicyFactory factory = factory(setOf("data-"));
        StringBuilder html = new StringBuilder("<p");
        for (int i = 0; i < PrefixAwarePolicyFactory.MAX_KNOWN_NAMES; i++) {
            html.append(" data-n").append(i).append("=\"1\"");
        }
        factory.forHtml(html.append(">text</p>").toString());

        factory.forHtml("<p data-new=\"1\">text</p>");

        assertEquals(PrefixAwarePolicyFactory.MAX_KNOWN_NAMES, builtWith.get(1).size());
        assertEquals(setOf("data-new"), builtWith.get(2));
    }

    @Test
    public void GIVEN_more_prefixed_names_than_the_maximum_WHEN_resolving_THEN_the_exact_names_factory_is_used_and_nothing_is_built() {
        PrefixAwarePolicyFactory factory = factory(setOf("data-"));
        PolicyFactory exactNamesFactory = factory.forHtml("");
        StringBuilder html = new StringBuilder("<p");
        for (int i = 0; i <= PrefixAwarePolicyFactory.MAX_KNOWN_NAMES; i++) {
            html.append(" data-n").append(i).append("=\"1\"");
        }

        assertSame(exactNamesFactory, factory.forHtml(html.append(">text</p>").toString()));
        assertEquals(1, builtWith.size());
    }

    @Test
    @Parameters({
            "<p data-x/onclick=\"1\">text</p>",
            "<p data-hX-on:click=\"1\">text</p>",
            "<p data-x:y=\"1\">text</p>",
            "<p data-x-=\"1\">text</p>",
            "<p data-x_=\"1\">text</p>",
    })
    public void GIVEN_a_prefixed_name_that_the_sanitizer_cannot_write_as_is_WHEN_resolving_THEN_it_is_not_collected(String html) {
        PrefixAwarePolicyFactory factory = factory(setOf("data-"));
        PolicyFactory exactNamesFactory = factory.forHtml("");

        assertSame(exactNamesFactory, factory.forHtml(html));
        assertEquals(1, builtWith.size());
    }

    @Test
    public void GIVEN_names_up_to_the_length_that_the_sanitizer_writes_WHEN_resolving_THEN_only_these_names_are_collected() {
        String longestName = "data-" + StringUtils.repeat('a', 123);
        String tooLongName = longestName + "a";

        factory(setOf("data-")).forHtml("<p " + longestName + "=\"1\" " + tooLongName + "=\"2\" data-x_y=\"3\">text</p>");

        assertEquals(setOf(longestName, "data-x_y"), builtWith.get(1));
    }

    @Test
    @Parameters({
            // no prefix in the HTML:
            "<p class=\"c\">text</p>, false",
            // the prefix in any case:
            "<p DATA-ID=\"1\">text</p>, true",
            // the prefix in the text, which only the lexer tells from an attribute:
            "<p>see data-id</p>, true",
    })
    public void GIVEN_html_WHEN_checking_for_a_prefix_THEN_only_html_that_contains_one_needs_the_name_collection(String html, boolean expected) {
        assertEquals(expected, factory(setOf("data-")).mayHavePrefixedNames(html));
    }

    @Test
    public void GIVEN_no_prefix_rule_WHEN_checking_for_a_prefix_THEN_no_html_needs_the_name_collection() {
        assertFalse(factory(Collections.emptySet()).mayHavePrefixedNames("<p data-id=\"1\">text</p>"));
    }

    @Test
    @Parameters({
            "data-*, data-",
            "DATA-*, data-",
            "data-chart-*, data-chart-",
    })
    public void GIVEN_a_prefix_rule_WHEN_reading_its_prefix_THEN_the_prefix_is_in_lower_case(String attribute, String expectedPrefix) {
        assertTrue(PrefixAwarePolicyFactory.isPrefix(attribute));
        assertEquals(expectedPrefix, PrefixAwarePolicyFactory.prefixOf(attribute));
    }

    @Test
    public void GIVEN_known_names_WHEN_resolving_html_whose_new_names_fit_under_the_maximum_THEN_the_known_names_are_kept() {
        PrefixAwarePolicyFactory factory = factory(setOf("data-"));
        StringBuilder first = new StringBuilder("<p");
        for (int i = 0; i < 200; i++) {
            first.append(" data-n").append(i).append("=\"1\"");
        }
        factory.forHtml(first.append(">text</p>").toString());
        StringBuilder second = new StringBuilder("<p data-new=\"1\"");
        for (int i = 100; i < 199; i++) {
            second.append(" data-n").append(i).append("=\"1\"");
        }

        factory.forHtml(second.append(">text</p>").toString());

        assertEquals(201, builtWith.get(2).size());
    }

    @Test
    public void GIVEN_a_prefix_in_upper_case_WHEN_resolving_THEN_it_matches_the_names_that_the_lexer_writes_in_lower_case() {
        factory(setOf("DATA-")).forHtml("<p data-id=\"1\">text</p>");

        assertEquals(setOf("data-id"), builtWith.get(1));
    }

    @Test
    @Parameters({
            "data-, <p class=\"c\">text</p>, 0",
            "data-, <p data-id=\"1\">text</p>, 1",
            ", <p data-id=\"1\">text</p>, 0",
    })
    public void GIVEN_html_WHEN_resolving_THEN_the_lexer_reads_it_only_if_it_contains_a_prefix(String prefix, String html, int expectedReads) {
        AtomicInteger reads = new AtomicInteger();
        PrefixAwarePolicyFactory factory = new PrefixAwarePolicyFactory(prefix.isEmpty() ? Collections.emptySet() : setOf(prefix),
                prefixedNames -> new HtmlPolicyBuilder().toFactory(),
                (value, receiver) -> {
                    reads.incrementAndGet();
                    HtmlSanitizer.sanitize(value, receiver);
                });

        factory.forHtml(html);

        assertEquals(expectedReads, reads.get());
    }
}
