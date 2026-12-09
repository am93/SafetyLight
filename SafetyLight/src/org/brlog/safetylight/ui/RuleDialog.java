package org.brlog.safetylight.ui;

import java.util.List;

import org.brlog.safetylight.mapping.MappingRule;
import org.brlog.safetylight.mapping.MappingRuleSet;
import org.brlog.safetylight.mapping.RuleKind;
import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.parse.TooltipParser;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

/** Add / edit one mapping rule with live validation and a "try it" field. */
final class RuleDialog extends TitleAreaDialog {
    private final MappingRule initial;
    private Combo kind;
    private Text pattern;
    private Combo env;
    private Text sample;
    private Label result;
    private MappingRule value;

    RuleDialog(Shell parent, MappingRule initial) {
        super(parent);
        this.initial = initial;
    }

    MappingRule rule() {
        return value;
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText(initial == null ? "Add mapping rule" : "Edit mapping rule"); //$NON-NLS-1$ //$NON-NLS-2$
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite) super.createDialogArea(parent);
        setTitle("Mapping rule"); //$NON-NLS-1$
        setMessage("Evaluation order: host:port rules, then host rules, then regular expressions (full match against host:port)."); //$NON-NLS-1$
        Composite c = new Composite(area, SWT.NONE);
        c.setLayout(new GridLayout(2, false));
        c.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        new Label(c, SWT.NONE).setText("Kind:"); //$NON-NLS-1$
        kind = new Combo(c, SWT.READ_ONLY);
        for (RuleKind k : RuleKind.values()) {
            kind.add(k.name());
        }
        kind.select(initial == null ? 0 : initial.kind().ordinal());

        new Label(c, SWT.NONE).setText("Pattern:"); //$NON-NLS-1$
        pattern = new Text(c, SWT.BORDER);
        GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
        gd.widthHint = 360;
        pattern.setLayoutData(gd);
        pattern.setText(initial == null ? "" : initial.pattern()); //$NON-NLS-1$

        new Label(c, SWT.NONE).setText("Environment:"); //$NON-NLS-1$
        env = new Combo(c, SWT.READ_ONLY);
        for (Environment e : Environment.values()) {
            env.add(e.name());
        }
        env.select(initial == null ? Environment.DEV.ordinal() : initial.environment().ordinal());

        new Label(c, SWT.NONE).setText("Try host:port:"); //$NON-NLS-1$
        sample = new Text(c, SWT.BORDER);
        sample.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        sample.setMessage("dev-is.example.test:5555"); //$NON-NLS-1$
        new Label(c, SWT.NONE);
        result = new Label(c, SWT.NONE);
        result.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Runnable v = this::validate;
        kind.addListener(SWT.Selection, e -> v.run());
        env.addListener(SWT.Selection, e -> v.run());
        pattern.addListener(SWT.Modify, e -> v.run());
        sample.addListener(SWT.Modify, e -> v.run());
        return area;
    }

    @Override
    protected Control createContents(Composite parent) {
        Control c = super.createContents(parent);
        validate();
        return c;
    }

    private void validate() {
        RuleKind k = RuleKind.values()[Math.max(0, kind.getSelectionIndex())];
        Environment e = Environment.values()[Math.max(0, env.getSelectionIndex())];
        String err = MappingRule.validate(k, pattern.getText());
        setErrorMessage(err);
        if (getButton(IDialogConstants.OK_ID) != null) {
            getButton(IDialogConstants.OK_ID).setEnabled(err == null);
        }
        String text = ""; //$NON-NLS-1$
        if (err == null && !sample.getText().trim().isEmpty()) {
            String hp = TooltipParser.normalizeHostPort(sample.getText());
            if (hp == null) {
                text = "Sample is not a valid host:port"; //$NON-NLS-1$
            } else {
                MappingRuleSet one = MappingRuleSet.build(List.of(new MappingRule(k, pattern.getText().trim(), e)));
                int colon = hp.lastIndexOf(':');
                Environment r = one.resolve(new org.brlog.safetylight.model.ServerRef(hp.substring(0, colon),
                        Integer.parseInt(hp.substring(colon + 1)), "-", "")); //$NON-NLS-1$ //$NON-NLS-2$
                text = r == Environment.UNKNOWN && e != Environment.UNKNOWN ? "Sample does not match this rule" //$NON-NLS-1$
                        : "Sample matches: " + r.name(); //$NON-NLS-1$
            }
        }
        result.setText(text);
    }

    @Override
    protected void okPressed() {
        RuleKind k = RuleKind.values()[kind.getSelectionIndex()];
        if (MappingRule.validate(k, pattern.getText()) != null) {
            return;
        }
        value = new MappingRule(k, pattern.getText().trim(), Environment.values()[env.getSelectionIndex()]);
        super.okPressed();
    }
}
