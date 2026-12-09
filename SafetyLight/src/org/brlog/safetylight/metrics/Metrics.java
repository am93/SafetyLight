package org.brlog.safetylight.metrics;

import java.util.concurrent.atomic.AtomicLong;

import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.model.SafetyState;

/** Lightweight counters; the diagnostics text contains counts, timings and the environment only, never host names. */
public final class Metrics {
    private final AtomicLong events = new AtomicLong();
    private final AtomicLong parses = new AtomicLong();
    private final AtomicLong cacheHits = new AtomicLong();
    private final AtomicLong repaints = new AtomicLong();
    private final AtomicLong nanos = new AtomicLong();
    private final AtomicLong itemRefreshes = new AtomicLong();
    private final AtomicLong itemUpdates = new AtomicLong();
    private volatile String lastIconLabel = "(none yet)";

    public void event() {
        events.incrementAndGet();
    }

    public void parsed() {
        parses.incrementAndGet();
    }

    public void cacheHit() {
        cacheHits.incrementAndGet();
    }

    public void repaint() {
        repaints.incrementAndGet();
    }

    /** The command item refresh was requested (refreshElements called). */
    public void itemRefresh() {
        itemRefreshes.incrementAndGet();
    }

    /** The updater ran and set the icon for {@code label}. */
    public void itemUpdated(String label) {
        itemUpdates.incrementAndGet();
        lastIconLabel = label;
    }

    public long itemRefreshes() {
        return itemRefreshes.get();
    }

    public long itemUpdates() {
        return itemUpdates.get();
    }

    public String lastIconLabel() {
        return lastIconLabel;
    }

    public void addNanos(long n) {
        nanos.addAndGet(n);
    }

    public long events() {
        return events.get();
    }

    public long parses() {
        return parses.get();
    }

    public long cacheHits() {
        return cacheHits.get();
    }

    public long repaints() {
        return repaints.get();
    }

    public long totalNanos() {
        return nanos.get();
    }

    /** Text for "Copy SafetyLight diagnostics". No server names, packages or tooltips. */
    public String diagnostics(SafetyState state, int ruleCount) {
        long ev = events.get();
        long n = nanos.get();
        StringBuilder sb = new StringBuilder(256);
        sb.append("SafetyLight diagnostics\n");
        sb.append("events seen: ").append(ev).append('\n');
        sb.append("tooltip parses: ").append(parses.get()).append('\n');
        sb.append("cache hits: ").append(cacheHits.get()).append('\n');
        sb.append("repaints: ").append(repaints.get()).append('\n');
        sb.append("total handling time: ").append(n / 1000).append(" us");
        if (ev > 0) {
            sb.append(" (avg ").append(n / ev / 1000).append(" us/event)");
        }
        sb.append('\n');
        sb.append("toolbar command item: last icon label '").append(lastIconLabel).append("', refreshes requested: ")
                .append(itemRefreshes.get()).append(", updateElement calls: ").append(itemUpdates.get()).append('\n');
        sb.append("mapping rules: ").append(ruleCount).append('\n');
        sb.append("regex evaluations aborted: ").append(MappingRuleSet.regexAborts()).append('\n');
        if (state != null) {
            sb.append("state: ").append(state.environment()).append(", label '").append(state.label()).append("'")
                    .append(", stale=").append(state.stale()).append(", manual=").append(state.manual())
                    .append(", source=").append(state.source().text()).append(", server detected=")
                    .append(state.server() != null).append('\n');
        }
        return sb.toString();
    }
}
