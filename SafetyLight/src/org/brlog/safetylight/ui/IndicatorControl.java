package org.brlog.safetylight.ui;

import org.brlog.safetylight.Activator;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.menus.WorkbenchWindowControlContribution;

/**
 * Toolbar contribution ({@code toolbar:org.eclipse.ui.main.toolbar}) hosting the {@link IndicatorPanel}: a plain
 * composite with one native label. No size overrides: SWT/the OS size the native widgets. Bound to its own window only;
 * if the contribution does not know its window an empty label is shown (never another window's state).
 */
public class IndicatorControl extends WorkbenchWindowControlContribution {
    @Override
    protected Control createControl(Composite parent) {
        try {
            IWorkbenchWindow w = getWorkbenchWindow();
            if (w != null) {
                return new IndicatorPanel(parent, w, WindowRegistry.serviceFor(w));
            }
        } catch (RuntimeException e) {
            Activator.log("Cannot create indicator", e); //$NON-NLS-1$
        }
        return new Label(parent, SWT.NONE);
    }
}
