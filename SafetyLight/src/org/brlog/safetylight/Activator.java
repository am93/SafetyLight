package org.brlog.safetylight;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.ui.WindowRegistry;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Plugin;
import org.eclipse.core.runtime.Status;
import org.osgi.framework.BundleContext;

/** Bundle activator (lazy), logging entry point and holder of the shared metrics. */
public class Activator extends Plugin {
    public static final String PLUGIN_ID = "org.brlog.safetylight"; //$NON-NLS-1$
    private static final int MAX_LOGGED = 5;
    private static final Metrics METRICS = new Metrics();
    private static final AtomicInteger LOGGED = new AtomicInteger();

    private static volatile Activator plugin;

    @Override
    public void start(BundleContext context) throws Exception {
        super.start(context);
        plugin = this;
    }

    @Override
    public void stop(BundleContext context) throws Exception {
        try {
            WindowRegistry.disposeAll();
        } catch (RuntimeException | LinkageError e) {
            log("Error while stopping SafetyLight", e); //$NON-NLS-1$
        } finally {
            plugin = null;
            super.stop(context);
        }
    }

    /** The per-user state directory of the bundle, or null when unavailable (bundle stopped, no workspace). */
    public static Path stateDirectory() {
        Activator a = plugin;
        if (a == null) {
            return null;
        }
        try {
            return a.getStateLocation().toFile().toPath();
        } catch (IllegalStateException | UnsupportedOperationException e) {
            return null;
        }
    }

    public static Metrics metrics() {
        return METRICS;
    }

    /**
     * Logs a short warning. Only the exception class is logged, never its message (it could contain a tooltip); at
     * most a handful of entries per session.
     */
    public static void log(String message, Throwable t) {
        Activator a = plugin;
        if (a == null || LOGGED.incrementAndGet() > MAX_LOGGED) {
            return;
        }
        String text = t == null ? message : message + ": " + t.getClass().getName(); //$NON-NLS-1$
        try {
            a.getLog().log(new Status(IStatus.WARNING, PLUGIN_ID, text));
        } catch (RuntimeException e) {
            // logging must never fail the caller
        }
    }
}
