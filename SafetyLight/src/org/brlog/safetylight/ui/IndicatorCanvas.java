package org.brlog.safetylight.ui;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.settings.ColorProfile;
import org.brlog.safetylight.settings.Contrast;
import org.brlog.safetylight.settings.Settings;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.FontMetrics;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.ToolBar;
import org.eclipse.swt.widgets.ToolItem;
import org.eclipse.ui.IWorkbenchWindow;

/**
 * Custom-painted indicator: a filled circle (light) and the label text on the environment colour. Colours come from the
 * {@link ColorProfile} and are created once per profile change and disposed with the widget. It repaints only when the
 * state, the colour profile or the text flag actually changed. Click or right-click opens the menu.
 *
 * <p>Sizing: {@link #computeSize} reports a preferred size from the real text extent (GC with the font in use, bold),
 * light diameter and padding, scaled with the font-derived DPI factor ({@link LabelLayoutMath}); long labels are
 * ellipsized. When the preferred size changes after a state change the enclosing toolbar item and layout are updated
 * once. Painting uses {@link #getClientArea()} only. UNVERIFIED inside Designer (SWT cannot run in the build).
 */
final class IndicatorCanvas extends Canvas {
    private static final Environment[] ENVS = Environment.values();

    private final IWorkbenchWindow window;
    private final SafetyService service;
    private final Consumer<SafetyState> stateListener = s -> post();
    private final Runnable settingsListener = this::post;
    private final AtomicBoolean pending = new AtomicBoolean();
    private final Font boldFont;

    private SafetyState shown;
    private ColorProfile profile;
    private boolean showText;
    private boolean textShown;
    private Layout layout;
    private Color[] bg;
    private Color[] fg;
    private Color[] light;

    private final MenuItem autoItem;
    private final MenuItem[] manualItems = new MenuItem[4];

    IndicatorCanvas(Composite parent, IWorkbenchWindow window, SafetyService service) {
        super(parent, SWT.DOUBLE_BUFFERED | SWT.NO_BACKGROUND);
        this.window = window;
        this.service = service;
        Font bold = null;
        try {
            FontData[] fd = getFont().getFontData();
            for (FontData f : fd) {
                f.setStyle(f.getStyle() | SWT.BOLD);
            }
            bold = new Font(getDisplay(), fd);
            setFont(bold);
        } catch (RuntimeException e) {
            // keep the default font
        }
        this.boldFont = bold;

        Menu menu = new Menu(this);
        autoItem = new MenuItem(menu, SWT.RADIO);
        autoItem.setText("Auto detect"); //$NON-NLS-1$
        autoItem.addListener(SWT.Selection, e -> choose(autoItem, ManualOverride.AUTO));
        ManualOverride[] manual = { ManualOverride.DEV, ManualOverride.SIT, ManualOverride.UAT, ManualOverride.PROD };
        for (int i = 0; i < manual.length; i++) {
            MenuItem mi = new MenuItem(menu, SWT.RADIO);
            ManualOverride mo = manual[i];
            mi.setText("Manual: " + mo.name()); //$NON-NLS-1$
            mi.addListener(SWT.Selection, e -> choose(mi, mo));
            manualItems[i] = mi;
        }
        new MenuItem(menu, SWT.SEPARATOR);
        MenuItem copy = new MenuItem(menu, SWT.PUSH);
        copy.setText("Copy SafetyLight diagnostics"); //$NON-NLS-1$
        copy.addListener(SWT.Selection, e -> Actions.copyDiagnostics(getDisplay(), service));
        MenuItem prefs = new MenuItem(menu, SWT.PUSH);
        prefs.setText("Preferences..."); //$NON-NLS-1$
        prefs.addListener(SWT.Selection, e -> Actions.openPreferences(getShell()));
        menu.addListener(SWT.Show, e -> refreshMenu());
        setMenu(menu);

        addListener(SWT.Paint, this::paint);
        addListener(SWT.MouseDown, e -> {
            if (e.button == 1) {
                refreshMenu();
                Point p = toDisplay(0, getSize().y);
                menu.setLocation(p.x, p.y);
                menu.setVisible(true);
            }
        });
        addListener(SWT.Dispose, e -> release());

        service.addListener(stateListener);
        SettingsStore.addListener(settingsListener);
        apply();
    }

    /** Result of measuring: everything drawing and sizing need, computed once per change. */
    private record Layout(boolean showText, String text, int fontHeight, double scale, int width, int height) {
        boolean sameSize(Layout o) {
            return o != null && width == o.width && height == o.height;
        }
    }

    /** Measures with a GC using the font in use (bold). Must run on the UI thread. */
    private Layout measure(String label, boolean withText) {
        GC gc = new GC(this);
        try {
            gc.setFont(getFont());
            FontMetrics fm = gc.getFontMetrics();
            int fh = fm.getHeight();
            double sc = LabelLayoutMath.scaleFor(fh);
            int h = LabelLayoutMath.preferredHeight(fh, sc);
            int d = LabelLayoutMath.lightDiameter(fh, h, sc);
            String text = ""; //$NON-NLS-1$
            int tw = 0;
            if (withText) {
                text = LabelLayoutMath.ellipsize(label, LabelLayoutMath.maxTextWidth(fm.getAverageCharWidth()),
                        t -> gc.textExtent(t).x);
                tw = gc.textExtent(text).x;
            }
            return new Layout(withText, text, fh, sc, LabelLayoutMath.preferredWidth(withText, tw, d, sc), h);
        } finally {
            gc.dispose();
        }
    }

    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        Layout l = layout;
        if (l == null || changed) {
            SafetyState s = shown != null ? shown : SafetyState.NO_SERVER;
            l = measure(s.label(), textShown);
        }
        return new Point(wHint != SWT.DEFAULT ? wHint : l.width(), hHint != SWT.DEFAULT ? hHint : l.height());
    }

    /** Stale and manual states always show their text: they must never be unmarked, whatever showText says. */
    private static boolean mustShowText(SafetyState s) {
        return s.stale() || s.manual();
    }

    private void choose(MenuItem item, ManualOverride o) {
        if (item.getSelection()) {
            service.setOverride(o);
        }
    }

    private void refreshMenu() {
        ManualOverride o = service.override();
        autoItem.setSelection(o == ManualOverride.AUTO);
        manualItems[0].setSelection(o == ManualOverride.DEV);
        manualItems[1].setSelection(o == ManualOverride.SIT);
        manualItems[2].setSelection(o == ManualOverride.UAT);
        manualItems[3].setSelection(o == ManualOverride.PROD);
    }

    /** Called on any thread; collapses bursts into one UI-thread run. */
    private void post() {
        if (isDisposed() || !pending.compareAndSet(false, true)) {
            return;
        }
        try {
            Display d = getDisplay();
            if (d.isDisposed()) {
                pending.set(false);
                return;
            }
            d.asyncExec(() -> {
                pending.set(false);
                try {
                    if (!isDisposed()) {
                        apply();
                    }
                } catch (SWTException e) {
                    // disposed while running
                }
            });
        } catch (SWTException e) {
            pending.set(false); // widget or display disposed meanwhile
        }
    }

    /** UI thread. Repaints only when something that is drawn changed. */
    private void apply() {
        SafetyState s = service.current();
        Settings st = SettingsStore.get();
        boolean profileChanged = !st.colors().equals(profile);
        boolean wantText = st.showText() || mustShowText(s);
        Layout next = measure(s.label(), wantText);
        boolean sizeChanged = !next.sameSize(layout);
        boolean flagChanged = st.showText() != showText;
        if (!profileChanged && !sizeChanged && !flagChanged && s.equals(shown) && next.equals(layout)) {
            return;
        }
        if (profileChanged) {
            rebuildColors(st.colors());
        }
        boolean first = layout == null;
        showText = st.showText();
        textShown = wantText;
        layout = next;
        shown = s;
        setToolTipText(Actions.describe(s));
        Activator.metrics().repaint();
        if (sizeChanged && !first) {
            relayout(next.width());
        }
        redraw();
    }

    /**
     * The preferred size changed after creation: update the toolbar item width (a separator item hosting this control,
     * possibly via a wrapper composite) and ask the layout chain to re-layout. Called only on a real size change, from
     * {@link #apply()}, which never runs during layout, so there is no loop. UNVERIFIED for the e4 main toolbar.
     */
    private void relayout(int newWidth) {
        try {
            Composite p = getParent();
            if (p == null || p.isDisposed()) {
                return;
            }
            for (Composite c = p; c != null; c = c.getParent()) {
                if (c instanceof ToolBar tb) {
                    for (ToolItem it : tb.getItems()) {
                        Control hosted = it.getControl();
                        if (hosted != null && (it.getStyle() & SWT.SEPARATOR) != 0 && isSelfOrDescendantOf(hosted)) {
                            if (it.getWidth() != newWidth) {
                                it.setWidth(newWidth);
                            }
                            break;
                        }
                    }
                    break;
                }
            }
            p.layout(true, true);
            requestLayout();
        } catch (RuntimeException e) {
            Activator.log("Cannot re-layout indicator", e); //$NON-NLS-1$
        }
    }

    private boolean isSelfOrDescendantOf(Control ancestor) {
        for (Control c = this; c != null; c = c.getParent()) {
            if (c == ancestor) {
                return true;
            }
        }
        return false;
    }

    private void rebuildColors(ColorProfile p) {
        disposeColors();
        bg = new Color[ENVS.length];
        fg = new Color[ENVS.length];
        light = new Color[ENVS.length];
        Display d = getDisplay();
        for (Environment e : ENVS) {
            ColorProfile.Colors c = p.get(e);
            bg[e.ordinal()] = rgb(d, c.background());
            // stored colours may predate the contrast rule: never draw text below 4.5:1
            int text = Contrast.ratio(c.background(), c.foreground()) >= 4.5 ? c.foreground()
                    : Contrast.foregroundFor(c.background());
            fg[e.ordinal()] = rgb(d, text);
            light[e.ordinal()] = rgb(d, c.light());
        }
        profile = p;
    }

    private static Color rgb(Display d, int v) {
        return new Color(d, (v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF);
    }

    private void disposeColors() {
        for (Color[] arr : new Color[][] { bg, fg, light }) {
            if (arr != null) {
                for (Color c : arr) {
                    if (c != null && !c.isDisposed()) {
                        c.dispose();
                    }
                }
            }
        }
        bg = null;
        fg = null;
        light = null;
    }

    private void paint(Event e) {
        Layout l = layout;
        if (shown == null || bg == null || l == null) {
            return;
        }
        int i = shown.environment().ordinal();
        GC gc = e.gc;
        Rectangle r = getClientArea();
        if (r.width <= 0 || r.height <= 0) {
            return;
        }
        // solid background over the whole client area
        gc.setBackground(bg[i]);
        gc.fillRectangle(r);
        try {
            gc.setAntialias(SWT.ON);
        } catch (RuntimeException ex) {
            // not supported: keep default
        }
        if (shown.stale()) {
            // hatch over the whole background (colour stays; the marker makes "last known" unmistakable)
            gc.setForeground(fg[i]);
            try {
                gc.setAlpha(80);
            } catch (RuntimeException ex) {
                // not supported: hatch is then drawn opaque
            }
            for (int hx = r.x - r.height; hx < r.x + r.width; hx += LabelLayoutMath.scale(7, l.scale())) {
                gc.drawLine(hx, r.y + r.height, hx + r.height, r.y);
            }
            try {
                gc.setAlpha(255);
            } catch (RuntimeException ex) {
                // not supported
            }
        }
        int pad = LabelLayoutMath.scale(LabelLayoutMath.PADDING_100, l.scale());
        int d = LabelLayoutMath.lightDiameter(l.fontHeight(), r.height, l.scale());
        int x = r.x + pad;
        int y = r.y + (r.height - d) / 2;
        // light: filled circle with a thin outline in the text colour (outline drawn inside the fill bounds)
        gc.setBackground(light[i]);
        gc.fillOval(x, y, d, d);
        gc.setForeground(fg[i]);
        gc.setLineWidth(1);
        gc.drawOval(x, y, d - 1, d - 1);
        if (l.showText() && !l.text().isEmpty()) {
            gc.setFont(getFont());
            gc.setForeground(fg[i]);
            Point ext = gc.textExtent(l.text());
            gc.drawString(l.text(), x + d + LabelLayoutMath.scale(LabelLayoutMath.GAP_100, l.scale()),
                    r.y + (r.height - ext.y) / 2, true);
        }
    }

    private void release() {
        service.removeListener(stateListener);
        SettingsStore.removeListener(settingsListener);
        disposeColors();
        if (boldFont != null && !boldFont.isDisposed()) {
            boldFont.dispose();
        }
    }
}
