package org.brlog.safetylight.mapping;

import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.parse.TooltipParser;

/**
 * One user rule: if the server matches {@code pattern} (interpreted by {@code kind}) it is {@code environment}.
 */
public record MappingRule(RuleKind kind, String pattern, Environment environment) {
    public static final int MAX_PATTERN_LENGTH = 256;
    static final int REGEX_FLAGS = Pattern.CASE_INSENSITIVE;

    public MappingRule {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(pattern, "pattern");
        Objects.requireNonNull(environment, "environment");
    }

    /** @return null when the rule is valid, otherwise a short message */
    public static String validate(RuleKind kind, String pattern) {
        if (kind == null) {
            return "Rule kind is missing";
        }
        if (pattern == null || pattern.trim().isEmpty()) {
            return "Pattern is empty";
        }
        if (pattern.length() > MAX_PATTERN_LENGTH) {
            return "Pattern is longer than " + MAX_PATTERN_LENGTH + " characters";
        }
        for (int i = 0; i < pattern.length(); i++) {
            if (Character.isISOControl(pattern.charAt(i))) {
                return "Pattern contains control characters";
            }
        }
        switch (kind) {
        case HOST_PORT:
            return TooltipParser.normalizeHostPort(pattern) == null ? "Expected host:port, e.g. dev-is.example.test:5555"
                    : null;
        case HOST:
            if (TooltipParser.normalizeHost(pattern) == null) {
                return hasPort(pattern.trim()) ? "A HOST rule must not contain a port (use HOST_PORT for host:port)"
                        : "Expected a host name, IPv4 or [IPv6] address";
            }
            return null;
        case REGEX:
        default:
            try {
                Pattern.compile(pattern.trim(), REGEX_FLAGS);
                return null;
            } catch (PatternSyntaxException e) {
                return "Invalid regular expression: " + e.getDescription();
            }
        }
    }

    private static boolean hasPort(String t) {
        if (t.startsWith("[")) {
            int close = t.indexOf(']');
            return close >= 0 && close + 1 < t.length() && t.charAt(close + 1) == ':';
        }
        return t.indexOf(':') >= 0;
    }

    public String validate() {
        return validate(kind, pattern);
    }
}
