package org.brlog.safetylight.ui;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.part.ViewPart;

/** Fallback view: same light and text plus server and package, sharing the per-window state model. */
public class SafetyView extends ViewPart {
    private SafetyService service;
    private Consumer<SafetyState> listener;
    private final AtomicBoolean pending = new AtomicBoolean();
    private Label server;
    private Label source;
    private Label hint;
    private Composite root;
    private final Runnable settingsListener = this::post;

    @Override
    public void createPartControl(Composite parent) {
        IWorkbenchWindow w = getSite().getWorkbenchWindow();
        service = WindowRegistry.serviceFor(w);
        root = new Composite(parent, SWT.NONE);
        root.setLayout(new GridLayout(1, false));
        IndicatorCanvas canvas = new IndicatorCanvas(root, w, service);
        GridData gd = new GridData(SWT.LEFT, SWT.TOP, false, false);
        gd.widthHint = 220;
        gd.heightHint = canvas.computeSize(SWT.DEFAULT, SWT.DEFAULT).y;
        canvas.setLayoutData(gd);
        server = new Label(root, SWT.NONE);
        server.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        source = new Label(root, SWT.NONE);
        source.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        hint = new Label(root, SWT.WRAP);
        hint.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        listener = s -> post();
        service.addListener(listener);
        SettingsStore.addListener(settingsListener);
        refresh();
    }

    private void post() {
        if (root == null || root.isDisposed() || !pending.compareAndSet(false, true)) {
            return;
        }
        try {
            Display d = root.getDisplay();
            d.asyncExec(() -> {
                pending.set(false);
                try {
                    if (!root.isDisposed()) {
                        refresh();
                    }
                } catch (SWTException e) {
                    // disposed while running
                }
            });
        } catch (SWTException e) {
            pending.set(false); // widget or display disposed meanwhile
        }
    }

    private void refresh() {
        SafetyState s = service.current();
        String srv = s.server() == null ? "Server: none detected" //$NON-NLS-1$
                : "Server: " + s.server().hostPort() + "   Package: " + s.server().packageName(); //$NON-NLS-1$ //$NON-NLS-2$
        if (!srv.equals(server.getText())) {
            server.setText(srv);
        }
        String src = "Source: " + s.source().text() + (s.stale() ? " (last known)" : ""); //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        if (!src.equals(source.getText())) {
            source.setText(src);
        }
        String h = service.rules().size() == 0
                ? "No mapping rules defined: every server is shown as UNKNOWN. Add rules in Preferences > SafetyLight." //$NON-NLS-1$
                : ""; //$NON-NLS-1$
        if (!h.equals(hint.getText())) {
            hint.setText(h);
            root.layout(true, true);
        }
    }

    @Override
    public void setFocus() {
        if (root != null && !root.isDisposed()) {
            root.setFocus();
        }
    }

    @Override
    public void dispose() {
        SettingsStore.removeListener(settingsListener);
        if (service != null && listener != null) {
            service.removeListener(listener);
        }
        super.dispose();
    }
}
