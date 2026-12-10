package org.brlog.safetylight.ui;

import java.util.Map;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.metrics.Metrics;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.IElementUpdater;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.menus.UIElement;
import org.eclipse.ui.services.IServiceLocator;

/**
 * Handler of the native toolbar command item. Always enabled (default {@link AbstractHandler#isEnabled()}), registered
 * through {@code org.eclipse.ui.handlers}. Execute opens the settings menu at the mouse position; the
 * {@link IElementUpdater} part sets the badge icon and tooltip of the item of the given window. The toolbar sizes the
 * item itself (16 px icon), no custom control is involved. The item text ({@link BadgeText#label}) is always shown
 * ({@code mode="FORCE_TEXT"}) and is independent of the "show text" preference. UNVERIFIED in Designer.
 */
public class IndicatorHandler extends AbstractHandler implements IElementUpdater {
    @Override
    public Object execute(ExecutionEvent event) throws ExecutionException {
        try {
            IWorkbenchWindow w = HandlerUtil.getActiveWorkbenchWindow(event);
            if (w != null && w.getShell() != null && !w.getShell().isDisposed()) {
                showMenu(w);
            }
        } catch (RuntimeException e) {
            Activator.log("Cannot open indicator menu", e); //$NON-NLS-1$
        }
        return null;
    }

    private static void showMenu(IWorkbenchWindow w) {
        Shell shell = w.getShell();
        Display display = shell.getDisplay();
        SafetyService service = WindowRegistry.serviceFor(w);
        ManualOverride current = service.override();
        Menu menu = new Menu(shell, SWT.POP_UP);
        item(menu, "Auto detect", current == ManualOverride.AUTO, () -> service.setOverride(ManualOverride.AUTO)); //$NON-NLS-1$
        for (ManualOverride mo : new ManualOverride[] { ManualOverride.DEV, ManualOverride.SIT, ManualOverride.UAT,
                ManualOverride.PROD }) {
            item(menu, "Manual: " + mo.name(), current == mo, () -> service.setOverride(mo)); //$NON-NLS-1$
        }
        new MenuItem(menu, SWT.SEPARATOR);
        MenuItem remember = new MenuItem(menu, SWT.CHECK);
        remember.setText("Remember toolbar position"); //$NON-NLS-1$
        remember.setSelection(PositionController.isRemembering());
        remember.addListener(SWT.Selection, e -> PositionController.setRemember(w, remember.getSelection()));
        MenuItem saveNow = new MenuItem(menu, SWT.PUSH);
        saveNow.setText("Save toolbar position now"); //$NON-NLS-1$
        saveNow.setEnabled(remember.getSelection());
        saveNow.addListener(SWT.Selection, e -> PositionController.saveNow(w, false));
        new MenuItem(menu, SWT.SEPARATOR);
        MenuItem copy = new MenuItem(menu, SWT.PUSH);
        copy.setText("Copy SafetyLight diagnostics"); //$NON-NLS-1$
        copy.addListener(SWT.Selection, e -> Actions.copyDiagnostics(display, service, null));
        MenuItem prefs = new MenuItem(menu, SWT.PUSH);
        prefs.setText("Preferences..."); //$NON-NLS-1$
        prefs.addListener(SWT.Selection, e -> Actions.openPreferences(shell));
        // dispose after the selection has been delivered
        menu.addListener(SWT.Hide, e -> display.asyncExec(() -> {
            if (!menu.isDisposed()) {
                menu.dispose();
            }
        }));
        Point p = display.getCursorLocation();
        menu.setLocation(p.x, p.y);
        menu.setVisible(true);
    }

    private static void item(Menu menu, String text, boolean selected, Runnable action) {
        MenuItem mi = new MenuItem(menu, SWT.RADIO);
        mi.setText(text);
        mi.setSelection(selected);
        mi.addListener(SWT.Selection, e -> {
            if (mi.getSelection()) {
                action.run();
            }
        });
    }

    @Override
    @SuppressWarnings("rawtypes")
    public void updateElement(UIElement element, Map parameters) {
        try {
            IWorkbenchWindow w = windowOf(element);
            if (w == null || Display.getCurrent() == null) {
                return;
            }
            WindowTracker tracker = WindowRegistry.trackerFor(w);
            SafetyState s = tracker.service().current();
            String label = BadgeText.label(s);
            Metrics m = Activator.metrics();
            m.elementClass(element.getClass().getName());
            try {
                element.setIcon(BadgeImages.descriptor(s.environment()));
                m.itemStep("icon", null); //$NON-NLS-1$
            } catch (RuntimeException | LinkageError e) {
                m.itemStep("icon", String.valueOf(e)); //$NON-NLS-1$
            }
            try {
                element.setText(label); // ALWAYS set: never blank, independent of the "show text" setting
                m.itemStep("text", null); //$NON-NLS-1$
            } catch (RuntimeException | LinkageError e) {
                m.itemStep("text", String.valueOf(e)); //$NON-NLS-1$
            }
            try {
                element.setTooltip(Actions.describe(s));
                m.itemStep("tooltip", null); //$NON-NLS-1$
            } catch (RuntimeException | LinkageError e) {
                m.itemStep("tooltip", String.valueOf(e)); //$NON-NLS-1$
            }
            tracker.shownSignature(IndicatorCommand.signature(s));
            Activator.metrics().itemUpdated(label);
            PositionController.onItemUpdated(w, tracker.positionRestore());
        } catch (RuntimeException | LinkageError e) {
            Activator.log("Cannot update indicator item", e); //$NON-NLS-1$
            Activator.metrics().error("updateElement: " + e); //$NON-NLS-1$
        }
    }

    private static IWorkbenchWindow windowOf(UIElement element) {
        IServiceLocator sl = element.getServiceLocator();
        IWorkbenchWindow w = sl == null ? null : sl.getService(IWorkbenchWindow.class);
        if (w == null) {
            IWorkbench wb = PlatformUI.getWorkbench();
            IWorkbenchWindow[] all = wb.getWorkbenchWindows();
            w = all.length == 1 ? all[0] : null; // never guess between several windows
        }
        return w;
    }
}
