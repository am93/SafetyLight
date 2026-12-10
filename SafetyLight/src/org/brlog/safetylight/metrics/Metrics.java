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

    private volatile String imageInfo = "(no badge generated yet)";
    private volatile String setIcon = "not called";
    private volatile String setText = "not called";
    private volatile String setTooltip = "not called";
    private volatile String lastError = "";
    private volatile String elementClass = "(none yet)";
    private volatile String iconPath = "(none yet)";
    private volatile String iconDescriptor = "(none yet)";
    private volatile String iconUrl = "(none yet)";
    private volatile String restoreOutcome = "not run";
    private volatile String positionStored = "(not read yet)";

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

    /** Description of the last generated badge image (see BadgeImages.describe). */
    public void imageInfo(String info) {
        imageInfo = info;
    }

    /** Outcome of one UIElement call: {@code step} is icon, text or tooltip; {@code error} null when it succeeded. */
    public void itemStep(String step, String error) {
        String r = error == null ? "ok" : "failed";
        if ("icon".equals(step)) {
            setIcon = r;
        } else if ("text".equals(step)) {
            setText = r;
        } else if ("tooltip".equals(step)) {
            setTooltip = r;
        }
        if (error != null) {
            error(step + ": " + error);
        }
    }

    /** Remembers the last problem, shortened to 120 characters. */
    public void error(String message) {
        String m = message == null ? "?" : message.replace('\n', ' ').replace('\r', ' ');
        lastError = m.length() > 120 ? m.substring(0, 120) : m;
    }

    /** Class name of the UIElement given to the updater (class name only). */
    public void elementClass(String name) {
        elementClass = name;
    }

    /**
     * Which route produced the icon given to {@code UIElement.setIcon}: a short description, the class name of the
     * descriptor and a path-free description of its URL.
     */
    public void iconPath(String path, String descriptorClass, String url) {
        iconPath = path;
        iconDescriptor = descriptorClass;
        iconUrl = url;
    }

    /** Outcome of the last toolbar position restore attempt (short text, toolbar ids only). */
    public void restore(String outcome) {
        restoreOutcome = outcome;
    }

    /** The stored toolbar position as last read or written (encoded; ids and numbers only). */
    public void positionStored(String encoded) {
        positionStored = encoded;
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
        sb.append("badge image: ").append(imageInfo).append('\n');
        sb.append("updater: setIcon ").append(setIcon).append(", setText ").append(setText).append(", setTooltip ")
                .append(setTooltip).append(", last error: ").append(lastError.isEmpty() ? "none" : lastError)
                .append('\n');
        sb.append("UIElement class: ").append(elementClass).append('\n');
        sb.append("icon: route ").append(iconPath).append(", descriptor class ").append(iconDescriptor)
                .append(", url ").append(iconUrl).append('\n');
        sb.append("toolbar position: restore ").append(restoreOutcome).append("; stored ").append(positionStored)
                .append('\n');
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
