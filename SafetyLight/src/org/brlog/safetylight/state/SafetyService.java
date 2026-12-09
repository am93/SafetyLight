package org.brlog.safetylight.state;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;

/**
 * Per-window state model (SWT-free). Holds the last detection, last known server state, manual override and rules;
 * listeners are notified only when the resulting state is not equal to the previous one.
 */
public final class SafetyService {
    private final Metrics metrics;
    private final List<Consumer<SafetyState>> listeners = new CopyOnWriteArrayList<>();
    private MappingRuleSet rules = MappingRuleSet.EMPTY;
    private ManualOverride override = ManualOverride.AUTO;
    private Detection lastDetection = Detection.NONE;
    private SafetyState lastServerState;
    private SafetyState current = SafetyState.NO_SERVER;

    public SafetyService(Metrics metrics) {
        this.metrics = metrics;
    }

    public void addListener(Consumer<SafetyState> l) {
        listeners.add(l);
    }

    public void removeListener(Consumer<SafetyState> l) {
        listeners.remove(l);
    }

    public int listenerCount() {
        return listeners.size();
    }

    public synchronized SafetyState current() {
        return current;
    }

    public synchronized MappingRuleSet rules() {
        return rules;
    }

    public synchronized ManualOverride override() {
        return override;
    }

    public void onDetection(Detection d) {
        update(() -> lastDetection = d == null ? Detection.NONE : d);
    }

    public void setOverride(ManualOverride o) {
        update(() -> override = o == null ? ManualOverride.AUTO : o);
    }

    public void setRules(MappingRuleSet r) {
        update(() -> rules = r == null ? MappingRuleSet.EMPTY : r);
    }

    private void update(Runnable change) {
        SafetyState next;
        synchronized (this) {
            change.run();
            SafetyState auto = StateResolver.resolve(lastDetection, lastServerState, ManualOverride.AUTO, rules);
            if (auto.server() != null && !auto.stale()) {
                lastServerState = auto;
            }
            next = override == ManualOverride.AUTO ? auto
                    : StateResolver.resolve(lastDetection, lastServerState, override, rules);
            if (next.equals(current)) {
                return;
            }
            current = next;
        }
        for (Consumer<SafetyState> l : listeners) {
            try {
                l.accept(next);
            } catch (RuntimeException e) {
                // a faulty listener must not break the others or the workbench
            }
        }
    }

    public String diagnostics() {
        SafetyState s;
        int n;
        synchronized (this) {
            s = current;
            n = rules.size();
        }
        return metrics.diagnostics(s, n);
    }
}
