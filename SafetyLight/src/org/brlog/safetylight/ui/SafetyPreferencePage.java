package org.brlog.safetylight.ui;

import java.util.ArrayList;
import java.util.List;

import org.brlog.safetylight.Activator;
import org.brlog.safetylight.mapping.MappingRule;
import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.settings.ColorProfile;
import org.brlog.safetylight.settings.Settings;
import org.brlog.safetylight.settings.SettingsCodec;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.ColorSelector;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

/** Preferences > SafetyLight: mapping rules, colours, title prefix, show text. */
public class SafetyPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {
    private final List<MappingRule> rules = new ArrayList<>();
    private Table table;
    private Label hint;
    private Button edit;
    private Button remove;
    private Button up;
    private Button down;
    private final ColorSelector[] background = new ColorSelector[Environment.values().length];
    private final ColorSelector[] light = new ColorSelector[Environment.values().length];
    private Button titlePrefix;
    private Button showText;
    private boolean loadFailed;

    @Override
    public void init(IWorkbench workbench) {
        noDefaultAndApplyButton();
    }

    @Override
    protected Control createContents(Composite parent) {
        Composite root = new Composite(parent, SWT.NONE);
        root.setLayout(new GridLayout(1, false));
        try {
            SettingsStore.loadNow(); // synchronous: waits for a load in flight, never shows unloaded defaults
        } catch (RuntimeException e) {
            Activator.log("Cannot load settings for the preference page", e); //$NON-NLS-1$
        }
        if (!SettingsStore.isLoaded()) {
            loadFailed = true;
            Label err = new Label(root, SWT.WRAP);
            err.setText("The stored SafetyLight settings could not be read. They are left untouched and nothing " //$NON-NLS-1$
                    + "can be saved from this page. Close the dialog and try again."); //$NON-NLS-1$
            err.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
            return root;
        }
        Settings s = SettingsStore.get();

        Label l = new Label(root, SWT.WRAP);
        l.setText("Maps the Integration Server of the active editor (host:port) to an environment. " //$NON-NLS-1$
                + "All matching rules count and the most critical environment wins (rule order does not matter; " //$NON-NLS-1$
                + "case-insensitive; HOST rules take a host without port). No match = UNKNOWN."); //$NON-NLS-1$
        GridData ld = new GridData(SWT.FILL, SWT.TOP, true, false);
        ld.widthHint = 500;
        l.setLayoutData(ld);
        hint = new Label(root, SWT.WRAP);
        hint.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

        Composite rulesArea = new Composite(root, SWT.NONE);
        rulesArea.setLayout(new GridLayout(2, false));
        rulesArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table = new Table(rulesArea, SWT.BORDER | SWT.FULL_SELECTION | SWT.SINGLE);
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        GridData td = new GridData(SWT.FILL, SWT.FILL, true, true);
        td.heightHint = 160;
        table.setLayoutData(td);
        String[] heads = { "Kind", "Pattern", "Environment" }; //$NON-NLS-1$ //$NON-NLS-2$ //$NON-NLS-3$
        int[] widths = { 90, 280, 100 };
        for (int i = 0; i < heads.length; i++) {
            TableColumn c = new TableColumn(table, SWT.NONE);
            c.setText(heads[i]);
            c.setWidth(widths[i]);
        }
        table.addListener(SWT.Selection, e -> updateButtons());
        table.addListener(SWT.MouseDoubleClick, e -> editRule());

        Composite buttons = new Composite(rulesArea, SWT.NONE);
        buttons.setLayout(new GridLayout(1, false));
        buttons.setLayoutData(new GridData(SWT.FILL, SWT.TOP, false, false));
        button(buttons, "Add...", this::addRule); //$NON-NLS-1$
        edit = button(buttons, "Edit...", this::editRule); //$NON-NLS-1$
        remove = button(buttons, "Remove", this::removeRule); //$NON-NLS-1$
        up = button(buttons, "Up", () -> move(-1)); //$NON-NLS-1$
        down = button(buttons, "Down", () -> move(1)); //$NON-NLS-1$

        Group colors = new Group(root, SWT.NONE);
        colors.setText("Colours (text colour is chosen automatically for contrast)"); //$NON-NLS-1$
        colors.setLayout(new GridLayout(5, false));
        colors.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        for (Environment e : Environment.values()) {
            int i = e.ordinal();
            new Label(colors, SWT.NONE).setText(e.name() + ":"); //$NON-NLS-1$
            new Label(colors, SWT.NONE).setText("Background"); //$NON-NLS-1$
            background[i] = new ColorSelector(colors);
            new Label(colors, SWT.NONE).setText("Light"); //$NON-NLS-1$
            light[i] = new ColorSelector(colors);
        }

        titlePrefix = new Button(root, SWT.CHECK);
        titlePrefix.setText("Prefix the window title with [ENV] (off by default; unverified in Designer)"); //$NON-NLS-1$
        showText = new Button(root, SWT.CHECK);
        showText.setText("Show text next to the light in the SafetyLight view (the toolbar item always shows its text)"); //$NON-NLS-1$

        load(s);
        return root;
    }

    private Button button(Composite parent, String text, Runnable r) {
        Button b = new Button(parent, SWT.PUSH);
        b.setText(text);
        b.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        b.addListener(SWT.Selection, e -> r.run());
        return b;
    }

    private void load(Settings s) {
        rules.clear();
        rules.addAll(s.rules());
        for (Environment e : Environment.values()) {
            ColorProfile.Colors c = s.colors().get(e);
            background[e.ordinal()].setColorValue(toRgb(c.background()));
            light[e.ordinal()].setColorValue(toRgb(c.light()));
        }
        titlePrefix.setSelection(s.titlePrefix());
        showText.setSelection(s.showText());
        refreshTable(-1);
    }

    private static RGB toRgb(int v) {
        return new RGB((v >> 16) & 0xFF, (v >> 8) & 0xFF, v & 0xFF);
    }

    private static int toInt(RGB c) {
        return (c.red << 16) | (c.green << 8) | c.blue;
    }

    private void refreshTable(int select) {
        table.removeAll();
        for (MappingRule r : rules) {
            TableItem it = new TableItem(table, SWT.NONE);
            it.setText(new String[] { r.kind().name(), r.pattern(), r.environment().name() });
        }
        if (select >= 0 && select < rules.size()) {
            table.setSelection(select);
        }
        hint.setText(hintText());
        hint.getParent().layout(true, true);
        updateButtons();
    }

    private String hintText() {
        if (rules.isEmpty()) {
            return "No rules defined: every server is shown as UNKNOWN until you add rules."; //$NON-NLS-1$
        }
        MappingRuleSet set = MappingRuleSet.build(rules);
        StringBuilder sb = new StringBuilder();
        for (String w : set.warnings()) {
            sb.append("Warning: ").append(w).append('\n'); //$NON-NLS-1$
        }
        for (String e : set.errors()) {
            sb.append("Ignored: ").append(e).append('\n'); //$NON-NLS-1$
        }
        if (rules.size() >= SettingsCodec.MAX_RULES) {
            sb.append("Maximum of ").append(SettingsCodec.MAX_RULES).append(" rules reached."); //$NON-NLS-1$ //$NON-NLS-2$
        }
        return sb.toString().trim();
    }

    private boolean capReached() {
        if (rules.size() >= SettingsCodec.MAX_RULES) {
            MessageDialog.openInformation(getShell(), "SafetyLight", //$NON-NLS-1$
                    "At most " + SettingsCodec.MAX_RULES + " rules are supported. Remove a rule or use a regular expression."); //$NON-NLS-1$ //$NON-NLS-2$
            return true;
        }
        return false;
    }

    private void updateButtons() {
        int i = table.getSelectionIndex();
        edit.setEnabled(i >= 0);
        remove.setEnabled(i >= 0);
        up.setEnabled(i > 0);
        down.setEnabled(i >= 0 && i < rules.size() - 1);
    }

    private void addRule() {
        if (capReached()) {
            return;
        }
        RuleDialog d = new RuleDialog(getShell(), null);
        if (d.open() == org.eclipse.jface.window.Window.OK && d.rule() != null) {
            rules.add(d.rule());
            refreshTable(rules.size() - 1);
        }
    }

    private void editRule() {
        int i = table.getSelectionIndex();
        if (i < 0) {
            return;
        }
        RuleDialog d = new RuleDialog(getShell(), rules.get(i));
        if (d.open() == org.eclipse.jface.window.Window.OK && d.rule() != null) {
            rules.set(i, d.rule());
            refreshTable(i);
        }
    }

    private void removeRule() {
        int i = table.getSelectionIndex();
        if (i >= 0) {
            rules.remove(i);
            refreshTable(Math.min(i, rules.size() - 1));
        }
    }

    private void move(int delta) {
        int i = table.getSelectionIndex();
        int j = i + delta;
        if (i >= 0 && j >= 0 && j < rules.size()) {
            MappingRule r = rules.remove(i);
            rules.add(j, r);
            refreshTable(j);
        }
    }

    @Override
    protected void performDefaults() {
        if (loadFailed) {
            return;
        }
        load(Settings.defaults());
        super.performDefaults();
    }

    @Override
    public boolean performOk() {
        if (titlePrefix == null && !loadFailed) {
            return true; // contents never created: nothing to save
        }
        if (loadFailed) {
            setErrorMessage("Settings could not be loaded; nothing was saved."); //$NON-NLS-1$
            return false;
        }
        ColorProfile p = ColorProfile.defaults();
        for (Environment e : Environment.values()) {
            int bg = toInt(background[e.ordinal()].getColorValue());
            int li = toInt(light[e.ordinal()].getColorValue());
            p = p.with(e, ColorProfile.Colors.of(bg, li));
        }
        if (!SettingsStore.save(new Settings(rules, p, titlePrefix.getSelection(), showText.getSelection()))) {
            setErrorMessage("Settings could not be saved (stored settings were not loaded)."); //$NON-NLS-1$
            return false;
        }
        return true;
    }
}
