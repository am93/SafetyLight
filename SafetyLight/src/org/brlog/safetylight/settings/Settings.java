package org.brlog.safetylight.settings;

import java.util.List;

import org.brlog.safetylight.mapping.MappingRule;

/**
 * All user settings. Default rules are empty: everything is UNKNOWN until configured. The window-title prefix is OFF by
 * default (unverified in Designer).
 */
public record Settings(List<MappingRule> rules, ColorProfile colors, boolean titlePrefix, boolean showText) {
    public Settings {
        rules = List.copyOf(rules);
    }

    public static Settings defaults() {
        return new Settings(List.of(), ColorProfile.defaults(), false, true);
    }
}
