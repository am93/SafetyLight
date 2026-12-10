package org.brlog.safetylight.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

import org.brlog.safetylight.state.SafetyService;
import org.eclipse.ui.IWindowListener;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

/** One {@link WindowTracker} per workbench window, created on demand and disposed when the window closes. */
public final class WindowRegistry {
    private static final Map<IWorkbenchWindow, WindowTracker> TRACKERS = new HashMap<>();
    private static IWindowListener windowListener;

    private WindowRegistry() {
    }

    /** Must be called on the UI thread. */
    public static synchronized SafetyService serviceFor(IWorkbenchWindow window) {
        return trackerFor(window).service();
    }

    /** Must be called on the UI thread. */
    static synchronized WindowTracker trackerFor(IWorkbenchWindow window) {
        WindowTracker t = TRACKERS.get(window);
        if (t == null) {
            if (windowListener == null) {
                windowListener = new IWindowListener() {
                    @Override
                    public void windowClosed(IWorkbenchWindow w) {
                        remove(w);
                    }

                    @Override
                    public void windowActivated(IWorkbenchWindow w) {
                    }

                    @Override
                    public void windowDeactivated(IWorkbenchWindow w) {
                    }

                    @Override
                    public void windowOpened(IWorkbenchWindow w) {
                    }
                };
                PlatformUI.getWorkbench().addWindowListener(windowListener);
            }
            SettingsStore.ensureLoadedAsync();
            PositionController.installShutdownHook();
            t = new WindowTracker(window);
            TRACKERS.put(window, t);
            t.start();
        }
        return t;
    }

    static synchronized void remove(IWorkbenchWindow w) {
        WindowTracker t = TRACKERS.remove(w);
        if (t != null) {
            t.dispose();
        }
    }

    public static synchronized void disposeAll() {
        for (WindowTracker t : new ArrayList<>(TRACKERS.values())) {
            t.dispose();
        }
        TRACKERS.clear();
        PositionController.removeShutdownHook();
        if (windowListener != null) {
            try {
                PlatformUI.getWorkbench().removeWindowListener(windowListener);
            } catch (RuntimeException e) {
                // workbench already shutting down
            }
            windowListener = null;
        }
    }
}
