package org.brlog.safetylight.settings;

import java.util.ArrayList;
import java.util.List;

import org.brlog.safetylight.mapping.MappingRule;
import org.brlog.safetylight.mapping.RuleKind;
import org.brlog.safetylight.model.Environment;

/** Encodes settings to single preference strings and decodes them tolerantly (invalid entries are skipped). */
public final class SettingsCodec {
    /** Max rules stored and loaded; the preference page enforces the same cap. */
    public static final int MAX_RULES = 500;
    private static final int MAX_ENCODED = 256 * 1024;

    private SettingsCodec() {
    }

    /** One rule per line: {@code KIND|ENV|pattern}. */
    public static String encodeRules(List<MappingRule> rules) {
        StringBuilder sb = new StringBuilder();
        if (rules != null) {
            int count = 0;
            for (MappingRule r : rules) {
                if (count >= MAX_RULES) {
                    break;
                }
                if (r == null || r.validate() != null) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                count++;
                sb.append(r.kind().name()).append('|').append(r.environment().name()).append('|')
                        .append(r.pattern().trim());
            }
        }
        return sb.toString();
    }

    /** Never throws; invalid or unknown lines are skipped. */
    public static List<MappingRule> decodeRules(String s) {
        List<MappingRule> out = new ArrayList<>();
        if (s == null || s.isEmpty() || s.length() > MAX_ENCODED) {
            return out;
        }
        for (String line : s.split("\\r?\\n|\\r")) {
            if (out.size() >= MAX_RULES) {
                break;
            }
            String[] f = line.split("\\|", 3);
            if (f.length != 3) {
                continue;
            }
            RuleKind kind;
            try {
                kind = RuleKind.valueOf(f[0].trim());
            } catch (IllegalArgumentException e) {
                continue;
            }
            Environment env = Environment.fromName(f[1]);
            if (env == null || MappingRule.validate(kind, f[2]) != null) {
                continue;
            }
            out.add(new MappingRule(kind, f[2].trim(), env));
        }
        return out;
    }

    public static String encodeColors(ColorProfile p) {
        return p.encode();
    }

    public static ColorProfile decodeColors(String s) {
        return ColorProfile.decode(s);
    }

    /** @return the parsed boolean, or {@code def} when {@code s} is neither "true" nor "false" */
    public static boolean decodeBoolean(String s, boolean def) {
        if (s == null) {
            return def;
        }
        String t = s.trim();
        if (t.equalsIgnoreCase("true")) {
            return true;
        }
        if (t.equalsIgnoreCase("false")) {
            return false;
        }
        return def;
    }
}
