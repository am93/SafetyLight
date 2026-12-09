package org.brlog.safetylight.ui;

import java.util.concurrent.atomic.AtomicBoolean;

import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.swt.widgets.Shell;

/**
 * Optional {@code [PROD] } prefix on the window title (OFF by default). UNVERIFIED in Designer. Only the exact prefix
 * applied by this class is ever removed again. The text is only set when the prefix is
 * missing or wrong, once per scheduled run (coalesced); there is no loop and no timer. {@link #ensure()} is called
 * after every detection event and on shell activation to re-apply the prefix after the workbench reset the title.
 */
final class TitlePrefix {
    private final Shell shell;
    private final SafetyService service;
    private final java.util.function.Consumer<SafetyState> stateListener = s -> ensure();
    private final Listener activateListener = e -> ensure();
    private final AtomicBoolean scheduled = new AtomicBoolean();
    /** Exact prefix SafetyLight itself put on the title (UI thread only); null when none is applied. */
    private String applied;
    private volatile boolean enabled;
    private volatile boolean disposed;

    TitlePrefix(Shell shell, SafetyService service) {
        this.shell = shell;
        this.service = service;
        service.addListener(stateListener);
        if (shell != null && !shell.isDisposed()) {
            shell.addListener(SWT.Activate, activateListener);
        }
    }

    void setEnabled(boolean on) {
        enabled = on;
        ensure();
    }

    /** Schedules one UI-thread check (coalesced). */
    void ensure() {
        if (disposed || shell == null || shell.isDisposed() || !scheduled.compareAndSet(false, true)) {
            return;
        }
        try {
            Display d = shell.getDisplay();
            if (d.isDisposed()) {
                scheduled.set(false);
                return;
            }
            d.asyncExec(this::apply);
        } catch (SWTException e) {
            scheduled.set(false); // shell or display disposed meanwhile
        }
    }

    private void apply() {
        scheduled.set(false);
        if (disposed || shell.isDisposed()) {
            return;
        }
        String text = shell.getText();
        String base = strip(text, applied);
        String desired = enabled ? prefixFor(service.current()) : null;
        if (desired == null) {
            if (!base.equals(text)) {
                shell.setText(base);
            }
            applied = null;
        } else if (!text.startsWith(desired) || (applied != null && !applied.equals(desired))) {
            shell.setText(desired + base);
            applied = desired;
        }
    }

    void dispose() {
        disposed = true;
        service.removeListener(stateListener);
        try {
            if (shell != null && !shell.isDisposed()) {
                shell.removeListener(SWT.Activate, activateListener);
                String text = shell.getText();
                String base = strip(text, applied);
                if (!base.equals(text)) {
                    shell.setText(base);
                }
                applied = null;
            }
        } catch (SWTException e) {
            // shell already gone
        }
    }

    /** @return {@code "[ENV] "} or null when nothing useful is known (no server and not manual) */
    static String prefixFor(SafetyState s) {
        if (s == null || (s.server() == null && !s.manual())) {
            return null;
        }
        return "[" + s.environment().name() + "] "; //$NON-NLS-1$ //$NON-NLS-2$
    }

    /**
     * Removes the prefix SafetyLight itself applied ({@code applied}, the exact string), nothing else: a foreign
     * {@code [dev] } or {@code [PROD] } at the start of the title is left alone.
     */
    static String strip(String text, String applied) {
        if (text == null) {
            return ""; //$NON-NLS-1$
        }
        if (applied != null && !applied.isEmpty() && text.startsWith(applied)) {
            return text.substring(applied.length());
        }
        return text;
    }
}
