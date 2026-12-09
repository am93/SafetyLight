package org.brlog.safetylight.parse;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.model.ServerRef;

/**
 * Small bounded LRU keyed by tooltip string, so re-activating an already seen tab does no parsing. Negative results
 * (other editors) are cached as well.
 */
public final class TooltipCache {
    public static final int DEFAULT_CAPACITY = 64;

    private final Metrics metrics;
    private final Map<String, Optional<ServerRef>> map;

    public TooltipCache(int capacity, Metrics metrics) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity");
        }
        this.metrics = metrics;
        this.map = new LinkedHashMap<>(16, 0.75f, true) {
            private static final long serialVersionUID = 1L;

            @Override
            protected boolean removeEldestEntry(Map.Entry<String, Optional<ServerRef>> eldest) {
                return size() > capacity;
            }
        };
    }

    /** Cached parse of {@code tooltip}; null tooltips are not cached and give empty. */
    public synchronized Optional<ServerRef> parse(String tooltip) {
        if (tooltip == null) {
            return Optional.empty();
        }
        Optional<ServerRef> hit = map.get(tooltip);
        if (hit != null) {
            if (metrics != null) {
                metrics.cacheHit();
            }
            return hit;
        }
        if (metrics != null) {
            metrics.parsed();
        }
        Optional<ServerRef> r = TooltipParser.parse(tooltip);
        map.put(tooltip, r);
        return r;
    }

    public synchronized int size() {
        return map.size();
    }

    public synchronized void clear() {
        map.clear();
    }
}
