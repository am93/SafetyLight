package org.brlog.safetylight.model;

import java.util.Objects;

/**
 * Immutable state shown by the indicator. Value equality drives "repaint only when changed".
 *
 * @param environment environment to show
 * @param server server the environment was derived from, or null
 * @param stale true when the active editor has no server and this is the last known one
 * @param manual true when the user forced the environment
 * @param label text for the indicator, e.g. {@code PROD}, {@code PROD (last)}, {@code PROD (manual)}, {@code no server}
 * @param source where the information came from
 */
public record SafetyState(Environment environment, ServerRef server, boolean stale, boolean manual, String label,
        Source source) {
    /** Initial state: nothing was ever detected. */
    public static final SafetyState NO_SERVER = new SafetyState(Environment.UNKNOWN, null, false, false, "no server",
            Source.NONE);

    public SafetyState {
        Objects.requireNonNull(environment, "environment");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(source, "source");
    }
}
