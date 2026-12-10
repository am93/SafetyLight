package org.brlog.safetylight.ui;

import java.util.List;

import org.eclipse.e4.ui.model.application.ui.basic.MWindow;
import org.eclipse.e4.ui.model.application.ui.menu.MHandledItem;
import org.eclipse.e4.ui.model.application.ui.menu.MToolItem;
import org.eclipse.e4.ui.workbench.modeling.EModelService;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.IWorkbenchWindow;

/**
 * Read-only diagnostics: what the e4 model and the SWT widget of the SafetyLight tool item look like (icon URI, whether
 * the SWT item has an image, its size). Uses only the public e4 model API ({@code org.eclipse.e4.ui.model.workbench},
 * {@code org.eclipse.e4.ui.workbench}, both optional bundles). UI thread, diagnostics only (never on the update path),
 * every failure is turned into a short text. The icon URI is reported without its path.
 */
final class ToolItemProbe {
    private ToolItemProbe() {
    }

    static String describe(IWorkbenchWindow window) {
        try {
            if (window == null) {
                return "no window"; //$NON-NLS-1$
            }
            EModelService ms = window.getService(EModelService.class);
            MWindow mw = window.getService(MWindow.class);
            if (ms == null || mw == null) {
                return "model service unavailable"; //$NON-NLS-1$
            }
            List<MToolItem> items = ms.findElements(mw, null, MToolItem.class, null);
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (MToolItem it : items) {
                if (!isOurs(it)) {
                    continue;
                }
                n++;
                if (n > 1) {
                    sb.append("; "); //$NON-NLS-1$
                }
                String uri = it.getIconURI();
                sb.append("iconURI ").append(uri == null || uri.isEmpty() ? "EMPTY" : BadgeFiles.describeUrl(uri)) //$NON-NLS-1$ //$NON-NLS-2$
                        .append(", label '").append(it.getLabel()).append("', visible ").append(it.isVisible()) //$NON-NLS-1$ //$NON-NLS-2$
                        .append(", toBeRendered ").append(it.isToBeRendered()); //$NON-NLS-1$
                Object w = it.getWidget();
                if (w instanceof ToolItem ti && !ti.isDisposed()) {
                    Image img = ti.getImage();
                    Rectangle b = ti.getBounds();
                    sb.append(", SWT image ").append(img == null ? "NONE" : img.getBounds().width + "x" + img.getBounds().height) //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                            .append(", SWT text '").append(ti.getText()).append("', item bounds ") //$NON-NLS-1$ //$NON-NLS-2$
                            .append(b.width).append('x').append(b.height);
                } else {
                    sb.append(", SWT widget ").append(w == null ? "none" : w.getClass().getSimpleName()); //$NON-NLS-1$ //$NON-NLS-2$
                }
            }
            return n == 0 ? "no tool item for the command found (of " + items.size() + " tool items)" : sb.toString(); //$NON-NLS-1$ //$NON-NLS-2$
        } catch (RuntimeException | LinkageError e) {
            return "probe failed: " + e.getClass().getSimpleName(); //$NON-NLS-1$
        }
    }

    private static boolean isOurs(MToolItem it) {
        if (it instanceof MHandledItem h && h.getCommand() != null) {
            return IndicatorCommand.COMMAND_ID.equals(h.getCommand().getElementId());
        }
        return false;
    }
}
