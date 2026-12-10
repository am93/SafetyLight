package org.brlog.safetylight.layout;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Where the SafetyLight toolbar sits among the children of a trim bar: the side of the bar, its id, the index (for
 * diagnostics only, it varies with perspective toolbars) and the ids of the nearest siblings before and after it.
 * SWT-free and e4-free: the e4 model is read and changed in {@code ui.ToolbarPlacement}, this class holds the codec and
 * the placement decision so that both are unit-testable.
 *
 * <p>
 * Encoded form (one preference string): {@code 1|SIDE|barId|index|before1,before2,before3|after1,after2,after3},
 * neighbours nearest first.
 */
public record TrimPosition(String side, String barId, int index, List<String> before, List<String> after) {
    /** Neighbour ids remembered on each side: a few, because single perspective toolbars come and go. */
    public static final int MAX_NEIGHBOURS = 3;
    private static final int MAX_ENCODED = 2048;
    private static final int MAX_ID = 200;
    private static final int MAX_INDEX = 10_000;
    private static final String VERSION = "1"; //$NON-NLS-1$

    public TrimPosition {
        side = side == null ? "" : side; //$NON-NLS-1$
        barId = barId == null ? "" : barId; //$NON-NLS-1$
        index = Math.max(0, Math.min(MAX_INDEX, index));
        before = sanitize(before);
        after = sanitize(after);
    }

    /** What to do with the toolbar. */
    public enum Outcome {
        /** Move it to {@link Placement#insertIndex()} (an index of the children without the toolbar itself). */
        APPLY,
        /** It already is where it should be. */
        ALREADY,
        /** None of the remembered neighbours exists (yet): leave it alone. */
        NO_NEIGHBOUR
    }

    /** @param insertIndex index into the child list with the toolbar removed; -1 unless {@link Outcome#APPLY} */
    public record Placement(Outcome outcome, int insertIndex) {
    }

    /**
     * Captures the position of {@code ownId} in {@code ids} (child ids in order, entries may be null).
     *
     * @return null when {@code ownId} is not in the list
     */
    public static TrimPosition capture(String side, String barId, List<String> ids, String ownId) {
        if (ids == null || ownId == null) {
            return null;
        }
        int own = ids.indexOf(ownId);
        if (own < 0) {
            return null;
        }
        List<String> before = new ArrayList<>();
        for (int i = own - 1; i >= 0 && before.size() < MAX_NEIGHBOURS; i--) {
            String id = ids.get(i);
            if (usable(id) && !ownId.equals(id)) {
                before.add(id);
            }
        }
        List<String> after = new ArrayList<>();
        for (int i = own + 1; i < ids.size() && after.size() < MAX_NEIGHBOURS; i++) {
            String id = ids.get(i);
            if (usable(id) && !ownId.equals(id)) {
                after.add(id);
            }
        }
        return new TrimPosition(side, barId, own, before, after);
    }

    /**
     * Decides where {@code ownId} should go in {@code ids} (the current children of the target trim bar, entries may
     * be null; {@code ownId} may or may not be among them). Directly after the nearest remembered predecessor that
     * exists, else directly before the nearest remembered successor that exists, else nothing.
     */
    public Placement resolve(String ownId, List<String> ids) {
        if (ids == null) {
            return new Placement(Outcome.NO_NEIGHBOUR, -1);
        }
        int current = ownId == null ? -1 : ids.indexOf(ownId);
        List<String> others = new ArrayList<>(ids);
        if (current >= 0) {
            others.remove(current);
        }
        int target = -1;
        for (String b : before) {
            int i = others.indexOf(b);
            if (i >= 0) {
                target = i + 1;
                break;
            }
        }
        if (target < 0) {
            for (String a : after) {
                int i = others.indexOf(a);
                if (i >= 0) {
                    target = i;
                    break;
                }
            }
        }
        if (target < 0) {
            return new Placement(Outcome.NO_NEIGHBOUR, -1);
        }
        target = Math.max(0, Math.min(others.size(), target));
        return target == current ? new Placement(Outcome.ALREADY, -1) : new Placement(Outcome.APPLY, target);
    }

    public String encode() {
        return VERSION + '|' + side + '|' + barId + '|' + index + '|' + String.join(",", before) + '|' //$NON-NLS-1$ //$NON-NLS-2$
                + String.join(",", after); //$NON-NLS-1$
    }

    /** Never throws; null for anything that is not a well-formed encoded position. */
    public static TrimPosition decode(String s) {
        if (s == null || s.isEmpty() || s.length() > MAX_ENCODED) {
            return null;
        }
        String[] f = s.split("\\|", -1); //$NON-NLS-1$
        if (f.length != 6 || !VERSION.equals(f[0]) || f[1].isEmpty() || !usable(f[1])) {
            return null;
        }
        if (!f[2].isEmpty() && !usable(f[2])) {
            return null;
        }
        int idx;
        try {
            idx = Integer.parseInt(f[3].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        List<String> b = split(f[4]);
        List<String> a = split(f[5]);
        if (b == null || a == null || (b.isEmpty() && a.isEmpty())) {
            return null;
        }
        return new TrimPosition(f[1], f[2], idx, b, a);
    }

    private static List<String> split(String s) {
        if (s.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> out = new ArrayList<>();
        for (String id : s.split(",", -1)) { //$NON-NLS-1$
            if (!usable(id)) {
                return null;
            }
            out.add(id);
        }
        return out.size() > MAX_NEIGHBOURS ? null : out;
    }

    private static List<String> sanitize(List<String> ids) {
        List<String> out = new ArrayList<>();
        if (ids != null) {
            for (String id : ids) {
                if (usable(id) && out.size() < MAX_NEIGHBOURS) {
                    out.add(id);
                }
            }
        }
        return Collections.unmodifiableList(out);
    }

    /** An id that survives the codec: non-empty, bounded, none of the separators, no control characters. */
    static boolean usable(String id) {
        if (id == null || id.isEmpty() || id.length() > MAX_ID) {
            return false;
        }
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c == '|' || c == ',' || c < ' ' || c == 0x7f) {
                return false;
            }
        }
        return true;
    }
}
