package org.brlog.safetylight.ui;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.model.Source;
import org.brlog.safetylight.parse.TooltipCache;
import org.brlog.safetylight.parse.TooltipParser;
import org.brlog.safetylight.state.Detection;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IPropertyListener;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchPartConstants;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.IWorkbenchWindow;

/**
 * Per-window detection: listens to part events of one window and to title changes of the active editor, reads the
 * editor tooltip (public API only) and feeds the {@link SafetyService}. Event driven, no polling, no timers.
 */
final class WindowTracker implements IPartListener2, IPropertyListener {
    private final IWorkbenchWindow window;
    private final Metrics metrics = Activator.metrics();
    private final SafetyService service = new SafetyService(metrics);
    private final TooltipCache cache = new TooltipCache(TooltipCache.DEFAULT_CAPACITY, metrics);
    private final TitlePrefix titlePrefix;
    private final Runnable settingsListener = this::onSettingsChanged;
    private IEditorPart watched;
    private IWorkbenchPartReference watchedRef;
    private final AtomicBoolean refreshPending = new AtomicBoolean();
    private final Consumer<SafetyState> stateListener = s -> requestItemRefresh();
    private volatile String shownSignature;
    private volatile boolean disposed;
    private final PositionController.Restore positionRestore = new PositionController.Restore();

    WindowTracker(IWorkbenchWindow window) {
        this.window = window;
        this.titlePrefix = new TitlePrefix(window.getShell(), service);
    }

    private void requestItemRefresh() {
        IndicatorCommand.requestRefresh(this, window, refreshPending);
    }

    SafetyService service() {
        return service;
    }

    PositionController.Restore positionRestore() {
        return positionRestore;
    }

    boolean isDisposed() {
        return disposed;
    }

    /** Signature of what the toolbar item last showed (null = never updated). */
    String shownSignature() {
        return shownSignature;
    }

    void shownSignature(String sig) {
        shownSignature = sig;
    }

    void start() {
        // listener first, then read: a load finishing in between is picked up by the listener
        SettingsStore.addListener(settingsListener);
        service.addListener(stateListener);
        onSettingsChanged();
        window.getPartService().addPartListener(this);
        IWorkbenchPage page = window.getActivePage();
        IEditorPart ed = page == null ? null : page.getActiveEditor();
        watch(ed, ed == null ? null : page.getReference(ed));
        detect(ed);
    }

    void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        SettingsStore.removeListener(settingsListener);
        service.removeListener(stateListener);
        try {
            window.getPartService().removePartListener(this);
        } catch (RuntimeException e) {
            // window already gone
        }
        watch(null, null);
        titlePrefix.dispose();
    }

    private void onSettingsChanged() {
        // may run on a job thread: SafetyService is thread safe, TitlePrefix marshals to the UI thread itself
        service.setRules(SettingsStore.ruleSet());
        titlePrefix.setEnabled(SettingsStore.get().titlePrefix());
        requestItemRefresh(); // colours may have changed
    }

    private void watch(IEditorPart editor, IWorkbenchPartReference ref) {
        if (watched == editor) {
            watchedRef = editor == null ? null : ref;
            return;
        }
        if (watched != null) {
            watched.removePropertyListener(this);
        }
        watched = editor;
        watchedRef = editor == null ? null : ref;
        if (editor != null) {
            editor.addPropertyListener(this);
        }
    }

    @Override
    public void partActivated(IWorkbenchPartReference ref) {
        onEditorEvent(ref);
    }

    @Override
    public void partBroughtToTop(IWorkbenchPartReference ref) {
        onEditorEvent(ref);
    }

    @Override
    public void partInputChanged(IWorkbenchPartReference ref) {
        if (watched != null && (ref == watchedRef || ref.getPart(false) == watched)) {
            detect(watched);
        }
    }

    private void onEditorEvent(IWorkbenchPartReference ref) {
        try {
            IWorkbenchPart p = ref.getPart(false);
            if (p instanceof IEditorPart editor) {
                watch(editor, ref);
                detect(editor);
            }
        } catch (RuntimeException e) {
            degrade(e);
        }
    }

    @Override
    public void partClosed(IWorkbenchPartReference ref) {
        try {
            if (!(ref instanceof IEditorReference)) {
                return;
            }
            IWorkbenchPart closed = ref.getPart(false);
            if (ref == watchedRef || (closed != null && closed == watched)) {
                watch(null, null);
            }
            IWorkbenchPage page = window.getActivePage();
            IEditorPart next = page == null ? null : page.getActiveEditor();
            if (next != null && (next == closed || page.getReference(next) == ref)) {
                next = null; // the editor that is being closed
            }
            if (next != null) {
                watch(next, page.getReference(next));
                detect(next);
            } else if (page != null && page.getEditorReferences().length > 1) {
                // other editors remain but none is active yet: keep the last known state
                service.onDetection(Detection.NONE);
            } else {
                detect(null);
            }
        } catch (RuntimeException e) {
            degrade(e);
        }
    }

    @Override
    public void propertyChanged(Object source, int propId) {
        try {
            if (propId != IWorkbenchPartConstants.PROP_TITLE || source != watched || watched == null || disposed) {
                return;
            }
            IEditorPart ed = watched;
            Shell shell = window.getShell();
            if (shell == null || shell.isDisposed()) {
                return;
            }
            Display d = shell.getDisplay();
            if (Display.getCurrent() == d) {
                detect(ed);
            } else if (!d.isDisposed()) {
                d.asyncExec(() -> {
                    if (!disposed && ed == watched) {
                        detect(ed);
                    }
                });
            }
        } catch (RuntimeException e) {
            // SWTException on a disposed shell/display or a part going away: ignore, next event corrects the state
        }
    }

    private void detect(IEditorPart editor) {
        long t0 = System.nanoTime();
        metrics.event();
        try {
            Detection d = editor != null ? fromEditor(editor) : fromTitle();
            service.onDetection(d);
        } catch (RuntimeException e) {
            degrade(e);
        } finally {
            metrics.addNanos(System.nanoTime() - t0);
        }
        titlePrefix.ensure();
    }

    private Detection fromEditor(IEditorPart editor) {
        String tip = editor.getTitleToolTip();
        Optional<ServerRef> r = cache.parse(tip);
        String used = tip;
        if (r.isEmpty() && !TooltipParser.looksLikeServerAsset(tip)) {
            IEditorInput input = editor.getEditorInput();
            if (input != null) {
                used = input.getToolTipText();
                r = cache.parse(used);
            }
        }
        if (r.isEmpty() && TooltipParser.looksLikeServerAsset(used)) {
            // server-asset-like but unreadable: environment unknown, never "last known"
            return Detection.UNPARSEABLE;
        }
        return Detection.of(r.orElse(null), Source.EDITOR);
    }

    /** Secondary, unverified source: only when there is no active editor at all. */
    private Detection fromTitle() {
        if (window.getShell() == null || window.getShell().isDisposed()) {
            return Detection.NONE;
        }
        return Detection.of(TooltipParser.parseFromTitle(window.getShell().getText()).orElse(null), Source.TITLE);
    }

    private void degrade(RuntimeException e) {
        Activator.log("Detection failed", e); //$NON-NLS-1$
        service.onDetection(Detection.NONE);
    }
}
