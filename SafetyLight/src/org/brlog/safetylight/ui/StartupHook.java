package org.brlog.safetylight.ui;

import org.brlog.safetylight.Activator;
import org.eclipse.core.commands.Command;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.commands.ICommandService;

/**
 * Early startup. The bundle activates lazily and the platform forwards {@code updateElement} to the handler only once
 * the handler is loaded, so without this the toolbar item shows its plugin.xml default until the first click.
 */
public final class StartupHook implements IStartup {
    @Override
    public void earlyStartup() {
        Display d = PlatformUI.getWorkbench().getDisplay();
        if (d != null && !d.isDisposed()) {
            d.asyncExec(StartupHook::loadIndicator);
        }
    }

    private static void loadIndicator() {
        try {
            for (IWorkbenchWindow w : PlatformUI.getWorkbench().getWorkbenchWindows()) {
                ICommandService cs = w.getService(ICommandService.class);
                if (cs == null) {
                    continue;
                }
                Command command = cs.getCommand(IndicatorCommand.COMMAND_ID);
                command.isEnabled(); // loads the handler now that the bundle is active
                cs.refreshElements(IndicatorCommand.COMMAND_ID, null);
            }
        } catch (RuntimeException e) {
            Activator.log("Cannot initialise toolbar item at startup", e); //$NON-NLS-1$
        }
    }
}
