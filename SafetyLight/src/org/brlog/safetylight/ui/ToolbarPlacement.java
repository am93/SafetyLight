package org.brlog.safetylight.ui;

import java.util.ArrayList;
import java.util.List;

import org.brlog.safetylight.layout.TrimPosition;
import org.brlog.safetylight.layout.TrimPosition.Outcome;
import org.brlog.safetylight.layout.TrimPosition.Placement;
import org.eclipse.e4.ui.model.application.ui.MElementContainer;
import org.eclipse.e4.ui.model.application.ui.MUIElement;
import org.eclipse.e4.ui.model.application.ui.basic.MTrimBar;
import org.eclipse.e4.ui.model.application.ui.basic.MTrimElement;
import org.eclipse.e4.ui.model.application.ui.basic.MTrimmedWindow;
import org.eclipse.ui.IWorkbenchWindow;

/**
 * Reads and changes the position of the SafetyLight toolbar in the trim bars of a window, through the public e4 model
 * API only ({@code org.eclipse.e4.ui.model.workbench}, optional bundle). UI thread only.
 *
 * <p>
 * Why this exists: the toolbar is a copy of the plugin.xml contribution that the platform marks
 * {@code persistState=false}, so {@code workbench.xmi} never contains it and {@code TrimBarRenderer} re-inserts it at
 * {@code after=additions} at every start. Moving it is done exactly like the drag and drop agent of the workbench
 * ({@code TrimDropAgent.dock}): not rendered, remove, add at the index, rendered again.
 *
 * <p>
 * Every method may throw {@link LinkageError} when the e4 bundles are absent; callers catch it.
 */
final class ToolbarPlacement {
    /** Id of the {@code <toolbar>} element in plugin.xml. */
    static final String TOOLBAR_ID = "org.brlog.safetylight.toolbar"; //$NON-NLS-1$

    private ToolbarPlacement() {
    }

    /** The current position of the toolbar in {@code window}, or null when it is not in a trim bar. */
    static TrimPosition capture(IWorkbenchWindow window) {
        MTrimmedWindow tw = window == null ? null : window.getService(MTrimmedWindow.class);
        if (tw == null) {
            return null;
        }
        for (MTrimBar bar : tw.getTrimBars()) {
            List<String> ids = ids(bar);
            if (ids.contains(TOOLBAR_ID)) {
                return TrimPosition.capture(String.valueOf(bar.getSide()), bar.getElementId(), ids, TOOLBAR_ID);
            }
        }
        return null;
    }

    /** One line for diagnostics; only toolbar ids, never texts. */
    static String describe(IWorkbenchWindow window) {
        TrimPosition p = capture(window);
        if (p == null) {
            return "toolbar not found in any trim bar"; //$NON-NLS-1$
        }
        return "trim bar " + (p.barId().isEmpty() ? "(no id)" : p.barId()) + " side " + p.side() + ", index " //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                + p.index() + ", before " + p.before() + ", after " + p.after(); //$NON-NLS-1$ //$NON-NLS-2$
    }

    /**
     * Moves the toolbar to the remembered place.
     *
     * @return a short outcome text starting with "applied", "already", "no neighbour" or "not applicable"
     */
    static String restore(IWorkbenchWindow window, TrimPosition saved) {
        MTrimmedWindow tw = window == null ? null : window.getService(MTrimmedWindow.class);
        if (tw == null || saved == null) {
            return "not applicable: no trimmed window or nothing stored"; //$NON-NLS-1$
        }
        MTrimElement own = null;
        for (MTrimBar bar : tw.getTrimBars()) {
            for (MTrimElement e : bar.getChildren()) {
                if (TOOLBAR_ID.equals(e.getElementId())) {
                    own = e;
                }
            }
        }
        if (own == null) {
            return "not applicable: toolbar not in the model"; //$NON-NLS-1$
        }
        MTrimBar target = targetBar(tw, saved);
        if (target == null) {
            return "not applicable: remembered trim bar (side " + saved.side() + ") does not exist"; //$NON-NLS-1$ //$NON-NLS-2$
        }
        Placement pl = saved.resolve(TOOLBAR_ID, ids(target));
        if (pl.outcome() == Outcome.ALREADY) {
            return "already in place"; //$NON-NLS-1$
        }
        if (pl.outcome() == Outcome.NO_NEIGHBOUR) {
            return "no neighbour: none of the remembered toolbars is there (yet)"; //$NON-NLS-1$
        }
        boolean rendered = own.isToBeRendered();
        MElementContainer<MUIElement> oldParent = own.getParent();
        // same sequence as TrimDropAgent.dock of the workbench drag and drop
        own.setToBeRendered(false);
        if (oldParent != null) {
            oldParent.getChildren().remove(own);
        }
        int idx = Math.max(0, Math.min(target.getChildren().size(), pl.insertIndex()));
        if (((MUIElement) target) != ((MUIElement) oldParent)) {
            target.setToBeRendered(true);
        }
        target.getChildren().add(idx, own);
        own.setToBeRendered(rendered);
        return "applied: moved to index " + idx; //$NON-NLS-1$
    }

    /** Default position: the last child of the trim bar that holds the toolbar (the rightmost item of a top bar). */
    static String moveToEnd(IWorkbenchWindow window) {
        MTrimmedWindow tw = window == null ? null : window.getService(MTrimmedWindow.class);
        if (tw == null) {
            return "not applicable: no trimmed window"; //$NON-NLS-1$
        }
        for (MTrimBar bar : tw.getTrimBars()) {
            for (MTrimElement own : bar.getChildren()) {
                if (!TOOLBAR_ID.equals(own.getElementId())) {
                    continue;
                }
                List<MTrimElement> kids = bar.getChildren();
                if (kids.get(kids.size() - 1) == own) {
                    return "already last"; //$NON-NLS-1$
                }
                boolean rendered = own.isToBeRendered();
                own.setToBeRendered(false);
                kids.remove(own);
                kids.add(own);
                own.setToBeRendered(rendered);
                return "applied: moved to the end"; //$NON-NLS-1$
            }
        }
        return "not applicable: toolbar not in the model"; //$NON-NLS-1$
    }

    private static MTrimBar targetBar(MTrimmedWindow tw, TrimPosition saved) {
        MTrimBar bySide = null;
        for (MTrimBar bar : tw.getTrimBars()) {
            if (String.valueOf(bar.getSide()).equals(saved.side())) {
                if (!saved.barId().isEmpty() && saved.barId().equals(bar.getElementId())) {
                    return bar;
                }
                if (bySide == null) {
                    bySide = bar;
                }
            }
        }
        return bySide;
    }

    private static List<String> ids(MTrimBar bar) {
        List<String> ids = new ArrayList<>();
        for (MTrimElement e : bar.getChildren()) {
            ids.add(e.getElementId());
        }
        return ids;
    }
}
