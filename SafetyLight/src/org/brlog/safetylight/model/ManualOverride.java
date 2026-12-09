package org.brlog.safetylight.model;

/** User choice: automatic detection or a fixed environment. */
public enum ManualOverride {
    AUTO(null), DEV(Environment.DEV), TEST(Environment.TEST), UAT(Environment.UAT), PROD(Environment.PROD);

    private final Environment environment;

    ManualOverride(Environment environment) {
        this.environment = environment;
    }

    /** @return the forced environment, or null for {@link #AUTO} */
    public Environment environment() {
        return environment;
    }
}
