package org.brlog.safetylight.ui;

import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.FontMetrics;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;

/**
 * Layout facts of the SafetyView indicator (the toolbar uses a native command item and has no control). Only SWT class simple names, bounds,
 * sizes, font height, DPI/zoom and the bounds of the sibling tool items: no host names, packages, texts or tooltips.
 */
final class LayoutDiagnostics {
    private LayoutDiagnostics() {
    }

    static String describe(Control label) {
        StringBuilder sb = new StringBuilder("\nSafetyView control layout (UNVERIFIED sizing)\n"); //$NON-NLS-1$
        if (label == null || label.isDisposed()) {
            return sb.append("  control disposed or absent\n").toString(); //$NON-NLS-1$
        }
        try {
            sb.append("control chain, label up to shell (bounds x,y,w,h / size w,h):\n"); //$NON-NLS-1$
            ToolBar bar = null;
            for (Control c = label; c != null; c = c.getParent()) {
                Rectangle b = c.getBounds();
                Point sz = c.getSize();
                sb.append("  ").append(name(c)).append(" bounds=").append(b.x).append(',').append(b.y).append(',') //$NON-NLS-1$ //$NON-NLS-2$
                        .append(b.width).append(',').append(b.height).append(" size=").append(sz.x).append(',') //$NON-NLS-1$
                        .append(sz.y).append('\n');
                if (bar == null && c instanceof ToolBar tb) {
                    bar = tb;
                }
                if (c instanceof Shell) {
                    break;
                }
            }
            FontData[] fd = label.getFont().getFontData();
            sb.append("label font height (points): ").append(fd.length > 0 ? fd[0].getHeight() : -1); //$NON-NLS-1$
            GC gc = new GC(label);
            try {
                gc.setFont(label.getFont());
                FontMetrics fm = gc.getFontMetrics();
                sb.append(", metrics height (px): ").append(fm.getHeight()); //$NON-NLS-1$
            } finally {
                gc.dispose();
            }
            sb.append('\n');
            Point dpi = label.getDisplay().getDPI();
            sb.append("display DPI: ").append(dpi.x).append(',').append(dpi.y); //$NON-NLS-1$
            sb.append(", monitor zoom: ").append(label.getShell().getMonitor().getZoom()).append('\n'); //$NON-NLS-1$
            Point pref = label.computeSize(org.eclipse.swt.SWT.DEFAULT, org.eclipse.swt.SWT.DEFAULT);
            sb.append("label computeSize(DEFAULT,DEFAULT): ").append(pref.x).append(',').append(pref.y).append('\n'); //$NON-NLS-1$
            if (bar != null) {
                sb.append("tool items of the parent toolbar (bounds x,y,w,h; * = hosts the indicator):\n"); //$NON-NLS-1$
                ToolItem[] items = bar.getItems();
                for (int i = 0; i < items.length; i++) {
                    Rectangle b = items[i].getBounds();
                    sb.append("  #").append(i).append(isAncestor(items[i].getControl(), label) ? " *" : "") //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
                            .append(" bounds=").append(b.x).append(',').append(b.y).append(',').append(b.width) //$NON-NLS-1$
                            .append(',').append(b.height).append('\n');
                }
            } else {
                sb.append("no ToolBar in the chain\n"); //$NON-NLS-1$
            }
        } catch (RuntimeException e) {
            sb.append("  layout diagnostics failed: ").append(e.getClass().getSimpleName()).append('\n'); //$NON-NLS-1$
        }
        return sb.toString();
    }

    private static boolean isAncestor(Control ancestor, Control c) {
        if (ancestor == null) {
            return false;
        }
        for (Control x = c; x != null; x = x.getParent()) {
            if (x == ancestor) {
                return true;
            }
        }
        return false;
    }

    private static String name(Control c) {
        String n = c.getClass().getSimpleName();
        return n.isEmpty() ? "(anonymous)" : n; //$NON-NLS-1$
    }
}
