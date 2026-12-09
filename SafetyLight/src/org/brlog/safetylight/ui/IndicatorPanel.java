package org.brlog.safetylight.ui;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.model.ManualOverride;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.settings.ColorProfile;
import org.brlog.safetylight.settings.Settings;
import org.brlog.safetylight.state.SafetyService;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.ui.IWorkbenchWindow;

/**
 * The indicator for toolbar and view: a plain {@link Composite} (GridLayout, no custom painting) holding ONE native
 * {@link Label} whose text carries the light ({@code ● DEV}) and whose colours are the environment colours. No size is
 * computed here: the native label is measured by SWT/the OS with the real (bold) font and DPI. The label is centred
 * vertically in whatever height the host gives, because a native label draws its text at the top of its client area.
 * Click or right-click opens the menu. UNVERIFIED inside Designer (SWT cannot run in the build).
 */
final class IndicatorPanel extends Composite {
    /** Horizontal and vertical padding in layout units (SWT scales layout margins itself). */
    private static final int MARGIN_WIDTH = 6;
    private static final int MARGIN_HEIGHT = 2;
    /** Set {@code -Dsafetylight.ascii=true} in eclipse.ini to use ASCII symbols instead of the Unicode light/warning. */
    private static final boolean ASCII = Boolean.getBoolean("safetylight.ascii"); //$NON-NLS-1$

    private final SafetyService service;
    private final Consumer<SafetyState> stateListener = s -> post();
    private final Runnable settingsListener = this::post;
    private final AtomicBoolean pending = new AtomicBoolean();
    private final Label label;
    private final Font boldFont;
    private final MenuItem autoItem;
    private final MenuItem[] manualItems = new MenuItem[4];

    private SafetyState shown;
    private ColorProfile.Colors shownColors;
    private String shownText;
    private Color bgColor;
    private Color fgColor;

    IndicatorPanel(Composite parent, IWorkbenchWindow window, SafetyService service) {
        super(parent, SWT.NONE);
        this.service = service;
        GridLayout gl = new GridLayout(1, false);
        gl.marginWidth = MARGIN_WIDTH;
        gl.marginHeight = MARGIN_HEIGHT;
        setLayout(gl);
        label = new Label(this, SWT.CENTER);
        label.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, true));
        Font bold = null;
        try {
            FontData[] fd = label.getFont().getFontData();
            for (FontData f : fd) {
                f.setStyle(f.getStyle() | SWT.BOLD);
            }
            bold = new Font(getDisplay(), fd);
            label.setFont(bold);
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
        copy.addListener(SWT.Selection, e -> Actions.copyDiagnostics(getDisplay(), service, label));
        MenuItem prefs = new MenuItem(menu, SWT.PUSH);
        prefs.setText("Preferences..."); //$NON-NLS-1$
        prefs.addListener(SWT.Selection, e -> Actions.openPreferences(getShell()));
        menu.addListener(SWT.Show, e -> refreshMenu());
        setMenu(menu);
        label.setMenu(menu);

        org.eclipse.swt.widgets.Listener click = e -> {
            if (e.button == 1) {
                refreshMenu();
                Point p = toDisplay(0, getSize().y);
                menu.setLocation(p.x, p.y);
                menu.setVisible(true);
            }
        };
        addListener(SWT.MouseDown, click);
        label.addListener(SWT.MouseDown, click);
        addListener(SWT.Dispose, e -> release());

        service.addListener(stateListener);
        SettingsStore.addListener(settingsListener);
        apply(false);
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
                        apply(true);
                    }
                } catch (SWTException e) {
                    // disposed while running
                }
            });
        } catch (SWTException e) {
            pending.set(false); // widget or display disposed meanwhile
        }
    }

    /**
     * UI thread, never inside a layout pass. Sets text and colours only when they changed; if the text changed after
     * creation, asks for ONE re-layout of the parent chain so the host recomputes the native preferred width.
     */
    private void apply(boolean relayout) {
        SafetyState s = service.current();
        Settings st = SettingsStore.get();
        ColorProfile.Colors colors = st.colors().get(s.environment());
        String text = IndicatorText.build(s, st.showText(), ASCII);
        boolean textChanged = !text.equals(shownText);
        boolean colorsChanged = !colors.equals(shownColors);
        if (!textChanged && !colorsChanged && s.equals(shown)) {
            return;
        }
        if (textChanged) {
            label.setText(text.replace("&", "&&")); // no mnemonics //$NON-NLS-1$ //$NON-NLS-2$
            shownText = text;
        }
        if (colorsChanged) {
            Color oldBg = bgColor;
            Color oldFg = fgColor;
            bgColor = rgb(colors.background());
            fgColor = rgb(IndicatorText.textColor(colors));
            setBackground(bgColor);
            label.setBackground(bgColor);
            label.setForeground(fgColor);
            dispose(oldBg);
            dispose(oldFg);
            shownColors = colors;
        }
        if (!s.equals(shown)) {
            String tip = Actions.describe(s);
            setToolTipText(tip);
            label.setToolTipText(tip);
        }
        shown = s;
        Activator.metrics().repaint();
        if (textChanged && relayout) {
            relayoutOnce();
        }
    }

    private void relayoutOnce() {
        try {
            if (!isDisposed()) {
                requestLayout(); // flushes the layout caches up the parent chain and lays out once, deferred
            }
        } catch (RuntimeException e) {
            Activator.log("Cannot re-layout indicator", e); //$NON-NLS-1$
        }
    }

    private Color rgb(int v) {
        return new Color(getDisplay(), (v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF);
    }

    private static void dispose(Color c) {
        if (c != null && !c.isDisposed()) {
            c.dispose();
        }
    }

    private void release() {
        service.removeListener(stateListener);
        SettingsStore.removeListener(settingsListener);
        dispose(bgColor);
        dispose(fgColor);
        bgColor = null;
        fgColor = null;
        if (boldFont != null && !boldFont.isDisposed()) {
            boldFont.dispose();
        }
    }
}
