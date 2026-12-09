package org.brlog.safetylight.ui;

import java.util.concurrent.atomic.AtomicBoolean;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.settings.ColorProfile;
import org.brlog.safetylight.settings.Settings;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.commands.ICommandService;

/** Shared facts and refresh logic of the native toolbar command item {@code org.brlog.safetylight.indicator}. */
final class IndicatorCommand {
    static final String COMMAND_ID = "org.brlog.safetylight.indicator"; //$NON-NLS-1$

    private IndicatorCommand() {
    }

    /** What the item currently shows: badge label plus colours plus tooltip; equal signatures need no refresh. */
    static String signature(SafetyState s, Settings st) {
        ColorProfile.Colors c = st.colors().get(s.environment());
        return BadgeText.key(BadgeText.label(s), c.background(), IndicatorText.textColor(c)) + '|'
                + Actions.describe(s);
    }

    /**
     * Any thread. Coalesces bursts into one UI-thread run that calls {@code refreshElements} only when what the item
     * shows would change; guarded against a disposed window.
     */
    static void requestRefresh(WindowTracker tracker, IWorkbenchWindow window, AtomicBoolean pending) {
        if (window == null || !pending.compareAndSet(false, true)) {
            return;
        }
        try {
            Shell shell = window.getShell();
            if (shell == null || shell.isDisposed()) {
                pending.set(false);
                return;
            }
            Display d = shell.getDisplay();
            d.asyncExec(() -> {
                pending.set(false);
                try {
                    refreshNow(tracker, window);
                } catch (RuntimeException e) {
                    Activator.log("Cannot refresh toolbar item", e); //$NON-NLS-1$
                }
            });
        } catch (SWTException e) {
            pending.set(false); // shell or display disposed meanwhile
        }
    }

    private static void refreshNow(WindowTracker tracker, IWorkbenchWindow window) {
        Shell shell = window.getShell();
        if (shell == null || shell.isDisposed() || tracker.isDisposed()) {
            return;
        }
        String sig = signature(tracker.service().current(), SettingsStore.get());
        if (sig.equals(tracker.shownSignature())) {
            return;
        }
        ICommandService cs = window.getService(ICommandService.class);
        if (cs != null) {
            Activator.metrics().itemRefresh();
            cs.refreshElements(COMMAND_ID, null);
        }
    }
}
