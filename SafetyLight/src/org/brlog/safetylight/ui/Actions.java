package org.brlog.safetylight.ui;

import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;

/** Shared UI actions of the indicator menu and the view. */
final class Actions {
    static final String PREFERENCE_PAGE_ID = "org.brlog.safetylight.ui.preferences"; //$NON-NLS-1$

    private Actions() {
    }

    /** @param probe the view indicator's label whose layout is described too (null from the toolbar item) */
    static void copyDiagnostics(Display display, SafetyService service, Control probe) {
        String model = modelProbe();
        String text = service.diagnostics() + model + (probe == null ? "" : LayoutDiagnostics.describe(probe));
        Clipboard cb = new Clipboard(display);
        try {
            cb.setContents(new Object[] { text }, new Transfer[] { TextTransfer.getInstance() });
        } finally {
            cb.dispose();
        }
    }

    /** One line about the e4 tool item; never throws (the e4 bundles are optional). */
    private static String modelProbe() {
        String info;
        String pos = null;
        try {
            IWorkbenchWindow w = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (w == null) {
                IWorkbenchWindow[] all = PlatformUI.getWorkbench().getWorkbenchWindows();
                w = all.length > 0 ? all[0] : null;
            }
            info = ToolItemProbe.describe(w);
            pos = ToolbarPlacement.describe(w);
        } catch (RuntimeException | LinkageError e) {
            info = "probe unavailable: " + e.getClass().getSimpleName(); //$NON-NLS-1$
            pos = pos == null ? info : pos;
        }
        PositionStore.Stored st = PositionStore.cached();
        return "tool item model (probed now): " + info + '\n' //$NON-NLS-1$
                + "toolbar position now: " + pos + "; remember " + (st == null || st.remember()) + '\n'; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
    }

    static void openPreferences(Shell shell) {
        PreferencesUtil.createPreferenceDialogOn(shell, PREFERENCE_PAGE_ID, new String[] { PREFERENCE_PAGE_ID }, null)
                .open();
    }

    /** Multi-line description used as tooltip. */
    static String describe(SafetyState s) {
        StringBuilder sb = new StringBuilder();
        sb.append(s.label()).append("\nEnvironment: ").append(s.environment().name()); //$NON-NLS-1$
        if (s.stale()) {
            sb.append(" (last known server; the active editor shows none - the real environment may differ)"); //$NON-NLS-1$
        }
        if (s.manual()) {
            sb.append(" (set manually)"); //$NON-NLS-1$
        }
        if (s.server() != null) {
            sb.append("\nServer: ").append(s.server().hostPort()); //$NON-NLS-1$
            sb.append("\nPackage: ").append(s.server().packageName()); //$NON-NLS-1$
        } else {
            sb.append("\nServer: none detected"); //$NON-NLS-1$
        }
        sb.append("\nSource: ").append(s.source().text()); //$NON-NLS-1$
        return sb.toString();
    }
}
