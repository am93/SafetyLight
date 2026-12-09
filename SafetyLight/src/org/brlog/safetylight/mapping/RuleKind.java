package org.brlog.safetylight.mapping;

/** Kind of a mapping rule, in evaluation order. */
public enum RuleKind {
    /** Exact {@code host:port}. */
    HOST_PORT,
    /** Host with any port. */
    HOST,
    /** Regular expression, full match against {@code host:port}. */
    REGEX
}
