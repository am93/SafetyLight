package org.brlog.safetylight.ui;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.settings.Settings;
import org.brlog.safetylight.settings.SettingsCodec;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.osgi.service.prefs.BackingStoreException;

/**
 * Holds the current settings in memory. Loading from the instance preferences runs in a background job; saving only
 * touches the in-memory node on the caller and flushes in a job. Only the SafetyLight keys are ever stored (the toolbar position keys belong to {@link PositionStore}).
 */
public final class SettingsStore {
    static final String K_RULES = "rules"; //$NON-NLS-1$
    /** Legacy key of the removed colour settings: never read, removed on the next save. */
    static final String K_COLORS_LEGACY = "colors"; //$NON-NLS-1$
    static final String K_TITLE = "titlePrefix"; //$NON-NLS-1$
    static final String K_TEXT = "showText"; //$NON-NLS-1$

    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
    private static volatile Settings current = Settings.defaults();
    private static volatile MappingRuleSet ruleSet = MappingRuleSet.EMPTY;
    /** True only after the stored settings were read and published successfully (or after a successful save). */
    private static volatile boolean loaded;
    private static boolean loadScheduled;

    private SettingsStore() {
    }

    /** @return true when the stored settings were loaded; {@link #save} refuses to run otherwise */
    public static boolean isLoaded() {
        return loaded;
    }

    public static Settings get() {
        return current;
    }

    public static MappingRuleSet ruleSet() {
        return ruleSet;
    }

    /** Listeners may be called on any thread. */
    public static void addListener(Runnable r) {
        LISTENERS.add(r);
    }

    public static void removeListener(Runnable r) {
        LISTENERS.remove(r);
    }

    /** Schedules the one-time background load (no I/O on the caller). */
    public static synchronized void ensureLoadedAsync() {
        if (loaded || loadScheduled) {
            return;
        }
        loadScheduled = true;
        Job job = new Job("SafetyLight: load settings") { //$NON-NLS-1$
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    loadNow();
                } catch (RuntimeException e) {
                    Activator.log("Cannot load settings", e); //$NON-NLS-1$
                } finally {
                    synchronized (SettingsStore.class) {
                        loadScheduled = false; // a failed load may be retried by the next caller
                    }
                }
                return Status.OK_STATUS;
            }
        };
        job.setSystem(true);
        job.schedule();
    }

    /**
     * Loads synchronously (used by the preference page). Concurrent callers wait for the load in flight; {@code
     * loaded} becomes true only after the stored values were read and published, so nobody can save over unloaded
     * settings. On failure the exception propagates and {@code loaded} stays false.
     */
    public static void loadNow() {
        Settings s;
        synchronized (SettingsStore.class) {
            if (loaded) {
                return;
            }
            IEclipsePreferences n = InstanceScope.INSTANCE.getNode(Activator.PLUGIN_ID);
            Settings d = Settings.defaults();
            s = new Settings(SettingsCodec.decodeRules(n.get(K_RULES, "")), //$NON-NLS-1$
                    SettingsCodec.decodeBoolean(n.get(K_TITLE, null), d.titlePrefix()),
                    SettingsCodec.decodeBoolean(n.get(K_TEXT, null), d.showText()));
            publish(s);
            loaded = true;
        }
        fire();
    }

    /**
     * Stores and applies {@code s}. Refuses (returns false, nothing written) when the stored settings could not be
     * loaded first, so a failed load never overwrites them.
     */
    public static boolean save(Settings s) {
        try {
            loadNow();
        } catch (RuntimeException e) {
            Activator.log("Cannot save settings: load failed", e); //$NON-NLS-1$
            return false;
        }
        IEclipsePreferences n = InstanceScope.INSTANCE.getNode(Activator.PLUGIN_ID);
        synchronized (SettingsStore.class) {
            n.put(K_RULES, SettingsCodec.encodeRules(s.rules()));
            n.remove(K_COLORS_LEGACY); // colours are fixed now; drop old stored data
            n.putBoolean(K_TITLE, s.titlePrefix());
            n.putBoolean(K_TEXT, s.showText());
            publish(s);
        }
        fire();
        Job job = new Job("SafetyLight: save settings") { //$NON-NLS-1$
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    n.flush();
                } catch (BackingStoreException e) {
                    Activator.log("Cannot save settings", e); //$NON-NLS-1$
                }
                return Status.OK_STATUS;
            }
        };
        job.setSystem(true);
        job.schedule();
        return true;
    }

    private static void publish(Settings s) {
        current = s;
        ruleSet = MappingRuleSet.build(s.rules());
    }

    private static void fire() {
        for (Runnable r : LISTENERS) {
            try {
                r.run();
            } catch (RuntimeException e) {
                Activator.log("Settings listener failed", e); //$NON-NLS-1$
            }
        }
    }
}
