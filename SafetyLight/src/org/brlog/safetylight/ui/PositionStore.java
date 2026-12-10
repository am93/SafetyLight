package org.brlog.safetylight.ui;

import java.util.function.Consumer;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.layout.TrimPosition;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.osgi.service.prefs.BackingStoreException;

/**
 * The remembered toolbar position in the instance preferences (two keys of the SafetyLight node). Reads on the UI
 * thread go through the cached value; the first read runs in a background job. Writes only touch the in-memory node,
 * the flush runs in a job (or synchronously from the shutdown hook, where no job would run any more).
 */
final class PositionStore {
    static final String K_POSITION = "toolbarPosition"; //$NON-NLS-1$
    static final String K_REMEMBER = "rememberToolbarPosition"; //$NON-NLS-1$

    /** @param raw the stored string or "" */
    record Stored(boolean remember, TrimPosition position, String raw) {
    }

    private static volatile Stored cached;

    private PositionStore() {
    }

    /** The last loaded or saved value, null before the first load. */
    static Stored cached() {
        return cached;
    }

    /** Loads in a system job and calls {@code then} on the job thread; never blocks the caller. */
    static void loadAsync(Consumer<Stored> then) {
        Stored c = cached;
        if (c != null) {
            then.accept(c);
            return;
        }
        Job job = new Job("SafetyLight: load toolbar position") { //$NON-NLS-1$
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    then.accept(loadNow());
                } catch (RuntimeException e) {
                    Activator.log("Cannot load toolbar position", e); //$NON-NLS-1$
                }
                return Status.OK_STATUS;
            }
        };
        job.setSystem(true);
        job.schedule();
    }

    /** Synchronous read (job thread, shutdown, or when the cache is empty). */
    static Stored loadNow() {
        IEclipsePreferences n = InstanceScope.INSTANCE.getNode(Activator.PLUGIN_ID);
        String raw = n.get(K_POSITION, ""); //$NON-NLS-1$
        Stored s = new Stored(n.getBoolean(K_REMEMBER, true), TrimPosition.decode(raw), raw);
        cached = s;
        return s;
    }

    /** Stores the position and the "remember" flag; {@code position == null} removes the stored position. */
    static void save(boolean remember, TrimPosition position, boolean synchronous) {
        IEclipsePreferences n = InstanceScope.INSTANCE.getNode(Activator.PLUGIN_ID);
        String raw = position == null ? "" : position.encode(); //$NON-NLS-1$
        if (raw.isEmpty()) {
            n.remove(K_POSITION);
        } else {
            n.put(K_POSITION, raw);
        }
        n.putBoolean(K_REMEMBER, remember);
        cached = new Stored(remember, position, raw);
        Activator.metrics().positionStored(raw.isEmpty() ? "none" : raw); //$NON-NLS-1$
        if (synchronous) {
            flush(n);
            return;
        }
        Job job = new Job("SafetyLight: save toolbar position") { //$NON-NLS-1$
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                flush(n);
                return Status.OK_STATUS;
            }
        };
        job.setSystem(true);
        job.schedule();
    }

    private static void flush(IEclipsePreferences n) {
        try {
            n.flush();
        } catch (BackingStoreException e) {
            Activator.log("Cannot save toolbar position", e); //$NON-NLS-1$
        }
    }
}
