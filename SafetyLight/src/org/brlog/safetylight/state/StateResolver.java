package org.brlog.safetylight.state;

import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.model.Source;

/**
 * Pure function from (detection, last known state, manual override, rules) to the state to show.
 *
 * <p>Safety rules: a stale state never looks less critical than what might be active (UAT/PROD keep their colour and
 * are marked "(last)"; DEV/TEST/UNKNOWN become UNKNOWN with the text "last: DEV"); a manual override never hides a more
 * critical detected environment; an editor that looks like a server asset but cannot be parsed is UNKNOWN.
 */
public final class StateResolver {
    private StateResolver() {
    }

    /**
     * @param detection what the active editor shows now (null = nothing detected yet)
     * @param last last state that carried a server (null = none ever seen)
     * @param override manual override (null = {@link ManualOverride#AUTO})
     * @param rules mapping rules (null = empty)
     */
    public static SafetyState resolve(Detection detection, SafetyState last, ManualOverride override,
            MappingRuleSet rules) {
        MappingRuleSet rs = rules == null ? MappingRuleSet.EMPTY : rules;
        ServerRef current = detection == null ? null : detection.server();
        boolean unparseable = detection != null && detection.unparseable() && current == null;
        ServerRef lastServer = last == null ? null : last.server();
        ServerRef known = current != null ? current : lastServer;

        Environment detected = null; // environment of the server in the active editor, if there is one
        if (current != null) {
            detected = rs.resolve(current);
        } else if (unparseable) {
            detected = Environment.UNKNOWN;
        }

        if (override != null && override.environment() != null) {
            Environment env = override.environment();
            if (detected != null && detected.isMoreCriticalThan(env)) {
                return new SafetyState(detected, known, false, true,
                        env.name() + " (manual) - active server is " + detected.name(), Source.MANUAL);
            }
            return new SafetyState(env, known, false, true, env.name() + " (manual)", Source.MANUAL);
        }
        if (current != null) {
            return new SafetyState(detected, current, false, false, detected.name(), detection.source());
        }
        if (unparseable) {
            return new SafetyState(Environment.UNKNOWN, null, false, false, "UNKNOWN (unreadable)",
                    detection.source());
        }
        if (lastServer != null) {
            Environment lastEnv = rs.resolve(lastServer);
            Source src = last.source() == Source.MANUAL || last.source() == Source.NONE ? Source.EDITOR
                    : last.source();
            if (lastEnv.severity() >= Environment.UAT.severity()) {
                return new SafetyState(lastEnv, lastServer, true, false, lastEnv.name() + " (last)", src);
            }
            return new SafetyState(Environment.UNKNOWN, lastServer, true, false, "last: " + lastEnv.name(), src);
        }
        return SafetyState.NO_SERVER;
    }
}
