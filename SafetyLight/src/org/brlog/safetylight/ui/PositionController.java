package org.brlog.safetylight.ui;

import java.util.concurrent.atomic.AtomicInteger;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.layout.TrimPosition;
import org.brlog.safetylight.metrics.Metrics;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchListener;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/**
 * Keeps the SafetyLight toolbar where the user put it. No polling and no model listeners: the position is captured at
 * workbench shutdown (and on demand from the indicator menu) and re-applied from the first toolbar item update of a
 * window, a few bounded times (late toolbars of other plugins may not exist yet). All e4 access is in
 * {@link ToolbarPlacement}; this class only needs the always present bundles, so it loads without the e4 bundles.
 */
final class PositionController {
    /** First try plus two retries (2 s and 5 s later, one-shot timers, not polling). */
    private static final int MAX_ATTEMPTS = 3;
    private static final int[] RETRY_DELAY_MS = { 2000, 3000 };

    /** True once a restore in this session reached a final state (applied, already, or nothing to restore). */
    private static volatile boolean restoreFinal;
    /** Encoded position seen at the last restore attempt; used to tell a user move from an unfinished restore. */
    private static volatile String encodedAtLastAttempt = ""; //$NON-NLS-1$
    private static IWorkbenchListener shutdownListener;

    private PositionController() {
    }

    /** Per-window restore state. */
    static final class Restore {
        private final AtomicInteger attempts = new AtomicInteger();
        private volatile boolean done;

        boolean begin() {
            return !done && attempts.get() == 0 && attempts.compareAndSet(0, 1);
        }
    }

    /** UI thread, called from the item updater: starts the restore once per window. */
    static void onItemUpdated(IWorkbenchWindow window, Restore state) {
        if (!state.begin()) {
            return;
        }
        Shell shell = window.getShell();
        if (shell == null || shell.isDisposed()) {
            return;
        }
        Display display = shell.getDisplay();
        PositionStore.loadAsync(stored -> {
            try {
                // after the contribution pass of the trim bar has finished
                display.asyncExec(() -> attempt(window, state, stored, display));
            } catch (SWTException e) {
                // display disposed: shutting down
            }
        });
    }

    private static void attempt(IWorkbenchWindow window, Restore state, PositionStore.Stored stored, Display display) {
        Metrics m = Activator.metrics();
        int n = state.attempts.get();
        String outcome;
        boolean fin;
        try {
            Shell shell = window.getShell();
            if (shell == null || shell.isDisposed()) {
                return;
            }
            if (!stored.remember()) {
                outcome = "disabled (remember toolbar position is off)"; //$NON-NLS-1$
                fin = true;
            } else if (stored.position() == null) {
                if (stored.raw().isEmpty()) {
                    // default: the rightmost item of the trim bar
                    outcome = "nothing stored yet, default far right: " + ToolbarPlacement.moveToEnd(window); //$NON-NLS-1$
                    fin = outcome.contains("applied") || outcome.contains("already"); //$NON-NLS-1$ //$NON-NLS-2$
                    if (outcome.contains("applied")) { //$NON-NLS-1$
                        refreshItem(window);
                    }
                } else {
                    outcome = "stored value unreadable, ignored"; //$NON-NLS-1$
                    fin = true;
                }
            } else {
                outcome = ToolbarPlacement.restore(window, stored.position());
                fin = outcome.startsWith("applied") || outcome.startsWith("already"); //$NON-NLS-1$ //$NON-NLS-2$
                if (outcome.startsWith("applied")) { //$NON-NLS-1$
                    refreshItem(window);
                }
            }
            noteEncoded(window);
        } catch (RuntimeException | LinkageError e) {
            Activator.log("Cannot restore toolbar position", e); //$NON-NLS-1$
            outcome = "failed: " + e.getClass().getSimpleName(); //$NON-NLS-1$
            fin = false;
        }
        m.restore("attempt " + n + ": " + outcome); //$NON-NLS-1$ //$NON-NLS-2$
        if (fin) {
            state.done = true;
            restoreFinal = true;
            return;
        }
        if (n < MAX_ATTEMPTS && !outcome.startsWith("failed")) { //$NON-NLS-1$
            state.attempts.incrementAndGet();
            try {
                display.timerExec(RETRY_DELAY_MS[n - 1], () -> attempt(window, state, stored, display));
            } catch (SWTException e) {
                // display disposed
            }
        } else {
            state.done = true;
        }
    }

    private static void noteEncoded(IWorkbenchWindow window) {
        TrimPosition p = ToolbarPlacement.capture(window);
        encodedAtLastAttempt = p == null ? "" : p.encode(); //$NON-NLS-1$
    }

    /** Re-rendering recreated the tool item: make the updater run again so badge, text and tooltip are set. */
    private static void refreshItem(IWorkbenchWindow window) {
        WindowTracker t = WindowRegistry.trackerFor(window);
        t.shownSignature(null);
        IndicatorCommand.requestRefresh(t, window, new java.util.concurrent.atomic.AtomicBoolean());
    }

    /** UI thread. Captures and stores the current position of the toolbar; false when it is not found. */
    static boolean saveNow(IWorkbenchWindow window, boolean synchronous) {
        try {
            TrimPosition p = ToolbarPlacement.capture(window);
            if (p == null) {
                return false;
            }
            PositionStore.save(true, p, synchronous);
            return true;
        } catch (RuntimeException | LinkageError e) {
            Activator.log("Cannot save toolbar position", e); //$NON-NLS-1$
            return false;
        }
    }

    /** UI thread. Switches the feature on or off; off also forgets the stored position. */
    static void setRemember(IWorkbenchWindow window, boolean on) {
        if (on) {
            if (!saveNow(window, false)) {
                PositionStore.Stored s = PositionStore.cached();
                PositionStore.save(true, s == null ? null : s.position(), false); // toolbar not found: keep what is stored
            }
        } else {
            PositionStore.save(false, null, false);
        }
    }

    static boolean isRemembering() {
        PositionStore.Stored s = PositionStore.cached();
        if (s == null) {
            try {
                s = PositionStore.loadNow();
            } catch (RuntimeException e) {
                return true;
            }
        }
        return s.remember();
    }

    /** Registers the shutdown hook once; UI thread. */
    static synchronized void installShutdownHook() {
        if (shutdownListener != null) {
            return;
        }
        shutdownListener = new IWorkbenchListener() {
            @Override
            public boolean preShutdown(IWorkbench workbench, boolean forced) {
                saveOnShutdown(workbench);
                return true;
            }

            @Override
            public void postShutdown(IWorkbench workbench) {
            }
        };
        PlatformUI.getWorkbench().addWorkbenchListener(shutdownListener);
    }

    static synchronized void removeShutdownHook() {
        if (shutdownListener != null) {
            try {
                PlatformUI.getWorkbench().removeWorkbenchListener(shutdownListener);
            } catch (RuntimeException e) {
                // workbench already shutting down
            }
            shutdownListener = null;
        }
    }

    /**
     * The trim bars are still intact in {@code preShutdown}. Never overwrites the stored position when this session's
     * restore did not finish and the toolbar has not been moved since (a failed restore must not erase the memory).
     */
    private static void saveOnShutdown(IWorkbench workbench) {
        try {
            PositionStore.Stored s = PositionStore.loadNow();
            if (!s.remember()) {
                return;
            }
            IWorkbenchWindow w = workbench.getActiveWorkbenchWindow();
            TrimPosition p = w == null ? null : ToolbarPlacement.capture(w);
            if (p == null) {
                for (IWorkbenchWindow x : workbench.getWorkbenchWindows()) {
                    p = ToolbarPlacement.capture(x);
                    if (p != null) {
                        break;
                    }
                }
            }
            if (p == null) {
                return;
            }
            String enc = p.encode();
            if (enc.equals(s.raw())) {
                return;
            }
            if (!restoreFinal && s.position() != null && enc.equals(encodedAtLastAttempt)) {
                Activator.metrics().restore("shutdown: kept stored position (restore never finished, toolbar not moved)"); //$NON-NLS-1$
                return;
            }
            PositionStore.save(true, p, true);
        } catch (RuntimeException | LinkageError e) {
            Activator.log("Cannot save toolbar position at shutdown", e); //$NON-NLS-1$
        }
    }
}
