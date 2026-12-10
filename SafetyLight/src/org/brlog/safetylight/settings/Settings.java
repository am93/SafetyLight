package org.brlog.safetylight.settings;

import java.util.List;

import org.brlog.safetylight.mapping.MappingRule;

/**
 * All user settings (colours are fixed and not a setting). Default rules are empty: everything is UNKNOWN until configured. The window-title prefix is OFF by
 * default (unverified in Designer).
 */
public record Settings(List<MappingRule> rules, boolean titlePrefix, boolean showText) {
    public Settings {
        rules = List.copyOf(rules);
    }

    public static Settings defaults() {
        return new Settings(List.of(), false, true);
    }
}
