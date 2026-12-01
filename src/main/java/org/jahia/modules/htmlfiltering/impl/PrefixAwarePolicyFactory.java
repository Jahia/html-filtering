package org.jahia.modules.htmlfiltering.impl;

import org.apache.commons.lang3.StringUtils;
import org.owasp.html.HtmlSanitizer;
import org.owasp.html.PolicyFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Gives the OWASP policy factory that sanitizes an HTML value, when the rules name attributes by prefix.
 * <p>
 * A rule attribute that ends in {@code -*}, such as {@code data-*}, is a prefix. OWASP Java HTML Sanitizer matches
 * attribute names exactly, so this class first reads the HTML to collect the attribute names that start with a prefix,
 * then builds a factory that names them. A value that contains no prefix uses the factory built with the exact names
 * only, and is read once.
 * <p>
 * A build takes far longer than a sanitization, so the class keeps the last factory built, with the names seen since
 * the last reset. A name that the HTML lacks changes nothing, so that factory serves each value whose names it knows.
 * When the known names would pass {@link #MAX_KNOWN_NAMES}, they restart from the names of the current value.
 */
final class PrefixAwarePolicyFactory {
    private static final Logger logger = LoggerFactory.getLogger(PrefixAwarePolicyFactory.class);
    // htmx reads data-hx-* as its hx-* attributes, so no prefix rule lets them through.
    private static final String HTMX_ALIAS_PREFIX = "data-hx-";
    // The lexer keeps the case of a name with a colon, and the renderer drops an invalid HTML name without a report.
    private static final Pattern WRITTEN_AS_IS = Pattern.compile("[a-z](?:[a-z0-9_-]{0,126}[a-z0-9])?");
    // Each element of a factory holds every allowed name, so a factory never names more than this.
    static final int MAX_KNOWN_NAMES = 256;

    private final Set<String> prefixes;
    private final Function<Set<String>, PolicyFactory> factoryForPrefixedNames;
    private final BiConsumer<String, HtmlSanitizer.Policy> lexer;
    private final PolicyFactory exactNamesFactory;
    private volatile KnownNamesFactory knownNamesFactory;

    /**
     * @param prefixes                the prefixes of the rules, such as {@code data-}
     * @param factoryForPrefixedNames builds the factory of the rules, where each prefix stands for the given names
     */
    PrefixAwarePolicyFactory(Set<String> prefixes, Function<Set<String>, PolicyFactory> factoryForPrefixedNames) {
        this(prefixes, factoryForPrefixedNames, HtmlSanitizer::sanitize);
    }

    /**
     * @param lexer reads the HTML into the given receiver: the lexer of the sanitizer, which a test can count
     */
    PrefixAwarePolicyFactory(Set<String> prefixes, Function<Set<String>, PolicyFactory> factoryForPrefixedNames,
                             BiConsumer<String, HtmlSanitizer.Policy> lexer) {
        this.lexer = lexer;
        this.prefixes = Collections.unmodifiableSet(prefixes.stream()
                .map(prefix -> prefix.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet()));
        this.factoryForPrefixedNames = factoryForPrefixedNames;
        this.exactNamesFactory = factoryForPrefixedNames.apply(Collections.emptySet());
        this.knownNamesFactory = new KnownNamesFactory(Collections.emptySet(), exactNamesFactory);
    }

    static boolean isPrefix(String attributeName) {
        return attributeName.endsWith("-*");
    }

    static String prefixOf(String attributeName) {
        return StringUtils.removeEnd(attributeName, "*").toLowerCase(Locale.ROOT);
    }

    PolicyFactory forHtml(String html) {
        if (!mayHavePrefixedNames(html)) {
            return exactNamesFactory;
        }
        Set<String> prefixedNames = collectPrefixedNames(html);
        if (prefixedNames.isEmpty()) {
            return exactNamesFactory;
        }
        if (prefixedNames.size() > MAX_KNOWN_NAMES) {
            logger.warn("An HTML value has {} attribute names that match the prefixes {}, more than {}: no prefix allows them,"
                    + " and only the names that a rule names exactly keep their rules", prefixedNames.size(), prefixes, MAX_KNOWN_NAMES);
            return exactNamesFactory;
        }
        KnownNamesFactory known = knownNamesFactory;
        return known.names.containsAll(prefixedNames) ? known.factory : addKnownNames(prefixedNames);
    }

    /**
     * Tells whether the HTML needs the second read that collects the prefixed names: only if it contains a prefix.
     */
    boolean mayHavePrefixedNames(String html) {
        return html != null && prefixes.stream().anyMatch(prefix -> StringUtils.containsIgnoreCase(html, prefix));
    }

    private synchronized PolicyFactory addKnownNames(Set<String> prefixedNames) {
        KnownNamesFactory known = knownNamesFactory;
        if (known.names.containsAll(prefixedNames)) {
            return known.factory;
        }
        Set<String> names = new HashSet<>(known.names);
        names.addAll(prefixedNames);
        if (names.size() > MAX_KNOWN_NAMES) {
            names = prefixedNames;
        }
        known = new KnownNamesFactory(names, factoryForPrefixedNames.apply(names));
        knownNamesFactory = known;
        return known.factory;
    }

    /**
     * Reads the HTML with the lexer of the sanitizer, so that the names match the names that the sanitizer checks.
     * A name that the sanitizer would not write as it is stays out, so the sanitizer removes it and reports it.
     */
    private Set<String> collectPrefixedNames(String html) {
        Set<String> prefixedNames = new HashSet<>();
        lexer.accept(html, new HtmlSanitizer.Policy() {
            @Override
            public void openTag(String elementName, List<String> attrs) {
                // attrs holds each name, followed by its value
                for (int i = 0; i < attrs.size(); i += 2) {
                    String name = attrs.get(i);
                    if (matchesAPrefix(name)) {
                        prefixedNames.add(name);
                    }
                }
            }

            @Override
            public void closeTag(String elementName) {
                // only the attributes matter
            }

            @Override
            public void text(String textChunk) {
                // only the attributes matter
            }

            @Override
            public void openDocument() {
                // only the attributes matter
            }

            @Override
            public void closeDocument() {
                // only the attributes matter
            }
        });
        return prefixedNames;
    }

    private boolean matchesAPrefix(String name) {
        return !name.startsWith(HTMX_ALIAS_PREFIX) && prefixes.stream().anyMatch(name::startsWith)
                && WRITTEN_AS_IS.matcher(name).matches();
    }

    private static final class KnownNamesFactory {
        private final Set<String> names;
        private final PolicyFactory factory;

        private KnownNamesFactory(Set<String> names, PolicyFactory factory) {
            this.names = names;
            this.factory = factory;
        }
    }
}
