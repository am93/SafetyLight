package org.brlog.safetylight.model;

import java.util.Locale;

/**
 * Environment of an Integration Server.
 *
 * <p>Severity order (least to most critical): {@code DEV(0) < SIT(1) < UNKNOWN(2) < UAT(3) < PROD(4)}. UNKNOWN is a
 * warning state: a server nobody classified must never look as harmless as DEV or SIT, but it is not claimed to be as
 * dangerous as UAT or PROD.
 */
public enum Environment {
    DEV(0), SIT(1), UNKNOWN(2), UAT(3), PROD(4);

    private final int severity;

    Environment(int severity) {
        this.severity = severity;
    }

    /** @return 0 (least critical) .. 4 (PROD) */
    public int severity() {
        return severity;
    }

    public boolean isMoreCriticalThan(Environment other) {
        return severity > other.severity;
    }

    /**
     * Case-insensitive lookup; null when {@code name} is null or not an environment. The legacy token {@code TEST}
     * (renamed to SIT in 0.1.1) is still accepted so stored settings keep working.
     */
    public static Environment fromName(String name) {
        if (name == null) {
            return null;
        }
        String n = name.trim().toUpperCase(Locale.ROOT);
        if (n.equals("TEST")) { //$NON-NLS-1$
            return SIT;
        }
        for (Environment e : values()) {
            if (e.name().equals(n)) {
                return e;
            }
        }
        return null;
    }
}
