package org.brlog.safetylight.ui;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.settings.ColorProfile;
import org.brlog.safetylight.settings.Settings;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.FontMetrics;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.ui.IWorkbenchWindow;

/**
 * Custom-painted indicator: a filled circle (light) and the label text on the environment colour. Colours come from the
 * {@link ColorProfile} and are created once per profile change and disposed with the widget. It repaints only when the
 * state, the colour profile or the text flag actually changed. Click or right-click opens the menu.
 */
final class IndicatorCanvas extends Canvas {
    private static final Environment[] ENVS = Environment.values();

    private final IWorkbenchWindow window;
    private final SafetyService service;
    private final Consumer<SafetyState> stateListener = s -> post();
    private final Runnable settingsListener = this::post;
    private final AtomicBoolean pending = new AtomicBoolean();
    private final int charWidth;
    private final int height;
    private final int textlessWidth;

    private SafetyState shown;
    private ColorProfile profile;
    private boolean showText;
    private boolean textShown;
    private int width;
    private Color[] bg;
    private Color[] fg;
    private Color[] light;

    private final MenuItem autoItem;
    private final MenuItem[] manualItems = new MenuItem[4];

    IndicatorCanvas(Composite parent, IWorkbenchWindow window, SafetyService service) {
        super(parent, SWT.DOUBLE_BUFFERED | SWT.NO_BACKGROUND);
        this.window = window;
        this.service = service;
        GC gc = new GC(this);
        FontMetrics fm;
        try {
            fm = gc.getFontMetrics();
        } finally {
            gc.dispose();
        }
        this.height = fm.getHeight() + 8;
        this.charWidth = fm.getAverageCharWidth();
        this.width = widthFor(22);
        this.textlessWidth = height + 8;

        Menu menu = new Menu(this);
        autoItem = new MenuItem(menu, SWT.RADIO);
        autoItem.setText("Auto detect"); //$NON-NLS-1$
        autoItem.addListener(SWT.Selection, e -> choose(autoItem, ManualOverride.AUTO));
        ManualOverride[] manual = { ManualOverride.DEV, ManualOverride.TEST, ManualOverride.UAT, ManualOverride.PROD };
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

    @Override
    public Point computeSize(int wHint, int hHint, boolean changed) {
        return new Point(wHint != SWT.DEFAULT ? wHint : (textShown ? width : textlessWidth),
                hHint != SWT.DEFAULT ? hHint : height);
    }

    private int widthFor(int chars) {
        return charWidth * Math.max(22, Math.min(chars + 2, 44)) + height;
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
        manualItems[1].setSelection(o == ManualOverride.TEST);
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
        int wantWidth = widthFor(s.label().length());
        boolean textChanged = wantText != textShown || (wantText && wantWidth != width);
        boolean flagChanged = st.showText() != showText;
        if (!profileChanged && !textChanged && !flagChanged && s.equals(shown)) {
            return;
        }
        if (profileChanged) {
            rebuildColors(st.colors());
        }
        boolean layoutChanged = textChanged;
        showText = st.showText();
        textShown = wantText;
        width = wantWidth;
        shown = s;
        setToolTipText(Actions.describe(s));
        Activator.metrics().repaint();
        if (layoutChanged && getParent() != null) {
            getParent().layout(true, true);
        }
        redraw();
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
            fg[e.ordinal()] = rgb(d, c.foreground());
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
        if (shown == null || bg == null) {
            return;
        }
        int i = shown.environment().ordinal();
        GC gc = e.gc;
        Rectangle r = getClientArea();
        gc.setBackground(bg[i]);
        gc.fillRectangle(r);
        int d = Math.max(6, Math.min(r.height - 8, 16));
        int x = 6;
        int y = r.y + (r.height - d) / 2;
        try {
            gc.setAntialias(SWT.ON);
        } catch (RuntimeException ex) {
            // not supported: keep default
        }
        if (shown.stale()) {
            // hatch over the whole background (colour stays; the marker makes "last known" unmistakable)
            gc.setForeground(fg[i]);
            try {
                gc.setAlpha(110);
            } catch (RuntimeException ex) {
                // not supported: hatch is then drawn opaque
            }
            for (int hx = r.x - r.height; hx < r.x + r.width; hx += 7) {
                gc.drawLine(hx, r.y + r.height, hx + r.height, r.y);
            }
            try {
                gc.setAlpha(255);
            } catch (RuntimeException ex) {
                // not supported
            }
        }
        gc.setBackground(light[i]);
        gc.fillOval(x, y, d, d);
        gc.setForeground(fg[i]);
        gc.drawOval(x, y, d, d);
        try {
            gc.setAlpha(255);
        } catch (RuntimeException ex) {
            // not supported
        }
        if (textShown) {
            gc.setForeground(fg[i]);
            Point ext = gc.textExtent(shown.label());
            gc.drawString(shown.label(), x + d + 6, r.y + (r.height - ext.y) / 2, true);
        }
    }

    private void release() {
        service.removeListener(stateListener);
        SettingsStore.removeListener(settingsListener);
        disposeColors();
    }
}
