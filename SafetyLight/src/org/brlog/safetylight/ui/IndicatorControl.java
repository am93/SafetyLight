package org.brlog.safetylight.ui;

import org.brlog.safetylight.Activator;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.menus.WorkbenchWindowControlContribution;

/**
 * Toolbar contribution ({@code toolbar:org.eclipse.ui.main.toolbar}) hosting the {@link IndicatorCanvas}. Bound to its
 * own window only; if the contribution does not know its window an empty label is shown (never another window's state).
 */
public class IndicatorControl extends WorkbenchWindowControlContribution {
    /**
     * Width of the toolbar item (used when the contribution is filled into a ToolBar as a separator item with a control).
     * Taken from the control's real, DPI-aware preferred size, never a constant. UNVERIFIED in Designer.
     */
    @Override
    protected int computeWidth(Control control) {
        if (control != null && !control.isDisposed()) {
            return control.computeSize(SWT.DEFAULT, SWT.DEFAULT, true).x;
        }
        return super.computeWidth(control);
    }

    @Override
    protected Control createControl(Composite parent) {
        try {
            IWorkbenchWindow w = getWorkbenchWindow();
            if (w != null) {
                return new IndicatorCanvas(parent, w, WindowRegistry.serviceFor(w));
            }
        } catch (RuntimeException e) {
            Activator.log("Cannot create indicator", e); //$NON-NLS-1$
        }
        return new Label(parent, SWT.NONE);
    }
}
