package org.brlog.safetylight.mapping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.parse.TooltipParser;

/**
 * Immutable, pre-compiled rule set. All matching rules (exact {@code host:port}, host, regex) are considered and the
 * most critical environment wins, so a broad rule can never mask a more critical specific one. Rule order does not
 * matter. Everything is case-insensitive. A server no rule matches is {@link Environment#UNKNOWN} - never DEV.
 * A regex that blows its step budget (or the stack) counts as "no match".
 */
public final class MappingRuleSet {
    /** Max {@code charAt} calls one regex rule may spend on one host:port before it is treated as "no match". */
    public static final int REGEX_STEP_BUDGET = 20_000;

    public static final MappingRuleSet EMPTY = new MappingRuleSet(Map.of(), Map.of(), List.of(), List.of(), List.of(),
            0);

    private static final AtomicLong REGEX_ABORTS = new AtomicLong();

    /** @return how many regex evaluations were aborted (budget, stack) and treated as "no match" since start */
    public static long regexAborts() {
        return REGEX_ABORTS.get();
    }

    private record CompiledRegex(Pattern pattern, Environment environment) {
    }

    private final Map<String, Environment> hostPort;
    private final Map<String, Environment> host;
    private final List<CompiledRegex> regexes;
    private final List<String> errors;
    private final List<String> warnings;
    private final int size;

    private MappingRuleSet(Map<String, Environment> hostPort, Map<String, Environment> host,
            List<CompiledRegex> regexes, List<String> errors, List<String> warnings, int size) {
        this.hostPort = hostPort;
        this.host = host;
        this.regexes = regexes;
        this.errors = errors;
        this.warnings = warnings;
        this.size = size;
    }

    /** Compiles the rules once. Invalid rules are skipped and reported in {@link #errors()}; never throws. */
    public static MappingRuleSet build(List<MappingRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return EMPTY;
        }
        Map<String, Environment> hp = new HashMap<>();
        Map<String, Environment> h = new HashMap<>();
        List<CompiledRegex> re = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        Map<String, Integer> firstIndex = new HashMap<>();
        int accepted = 0;
        int index = 0;
        for (MappingRule r : rules) {
            index++;
            if (r == null) {
                continue;
            }
            String err = r.validate();
            if (err != null) {
                errors.add("Rule " + index + ": " + err);
                continue;
            }
            String p = r.pattern().trim();
            switch (r.kind()) {
            case HOST_PORT:
                addKeyed(hp, "HOST_PORT", TooltipParser.normalizeHostPort(p), r.environment(), index, firstIndex,
                        warnings);
                break;
            case HOST:
                addKeyed(h, "HOST", TooltipParser.normalizeHost(p), r.environment(), index, firstIndex, warnings);
                break;
            case REGEX:
            default:
                try {
                    re.add(new CompiledRegex(Pattern.compile(p, MappingRule.REGEX_FLAGS), r.environment()));
                } catch (PatternSyntaxException e) {
                    errors.add("Rule " + index + ": Invalid regular expression: " + e.getDescription());
                    continue;
                }
                break;
            }
            accepted++;
        }
        return new MappingRuleSet(Map.copyOf(hp), Map.copyOf(h), List.copyOf(re), Collections.unmodifiableList(errors),
                Collections.unmodifiableList(warnings), accepted);
    }

    /** Keeps the more critical environment when a key is defined twice and records a warning. */
    private static void addKeyed(Map<String, Environment> map, String kind, String key, Environment env, int index,
            Map<String, Integer> firstIndex, List<String> warnings) {
        Environment old = map.get(key);
        String id = kind + ' ' + key;
        if (old == null) {
            map.put(key, env);
            firstIndex.put(id, index);
            return;
        }
        int first = firstIndex.get(id);
        if (old == env) {
            warnings.add("Rule " + index + " duplicates rule " + first + " (" + kind + " " + key + ")");
        } else {
            Environment winner = env.isMoreCriticalThan(old) ? env : old;
            map.put(key, winner);
            warnings.add("Rule " + index + " conflicts with rule " + first + " (" + kind + " " + key + ": " + old
                    + " vs " + env + "); the more critical " + winner + " is used");
        }
    }

    /** @return messages for skipped rules (empty when all were accepted) */
    public List<String> errors() {
        return errors;
    }

    /** @return messages about duplicate or conflicting keys (the more critical environment is used) */
    public List<String> warnings() {
        return warnings;
    }

    /** @return number of accepted rules */
    public int size() {
        return size;
    }

    /** @return the most critical environment among all matching rules, UNKNOWN when none matches */
    public Environment resolve(ServerRef server) {
        if (server == null) {
            return Environment.UNKNOWN;
        }
        String hostPortKey = server.hostPort();
        Environment best = hostPort.get(hostPortKey);
        best = moreCritical(best, host.get(server.host()));
        for (CompiledRegex r : regexes) {
            if (best == Environment.PROD) {
                break;
            }
            if (best != null && !r.environment().isMoreCriticalThan(best)) {
                continue; // cannot change the outcome
            }
            if (matches(r.pattern(), hostPortKey)) {
                best = r.environment();
            }
        }
        return best == null ? Environment.UNKNOWN : best;
    }

    private static Environment moreCritical(Environment a, Environment b) {
        if (a == null) {
            return b;
        }
        return b != null && b.isMoreCriticalThan(a) ? b : a;
    }

    private static boolean matches(Pattern p, String text) {
        try {
            return p.matcher(new GuardedCharSequence(text, REGEX_STEP_BUDGET)).matches();
        } catch (RuntimeException | StackOverflowError ex) {
            // pathological pattern (budget, stack, engine bug): "no match", counted
            REGEX_ABORTS.incrementAndGet();
            return false;
        }
    }
}
