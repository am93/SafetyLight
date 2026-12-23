package org.brlog.safetylight.tests;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.osgi.framework.FrameworkUtil;

/** Without a startup extension the lazy bundle stays inactive and the toolbar item shows its plugin.xml default. */
class StartupTest {
    @Test
    void pluginContributesEarlyStartup() throws Exception {
        URL u = FrameworkUtil.getBundle(StartupTest.class).getEntry("plugin.xml");
        assertNotNull(u, "plugin.xml missing from the bundle");
        try (InputStream in = u.openStream()) {
            String xml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(xml.contains("org.eclipse.ui.startup"), "no org.eclipse.ui.startup extension");
            assertTrue(xml.contains("org.brlog.safetylight.ui.StartupHook"), "startup class not registered");
        }
        assertNotNull(Class.forName("org.brlog.safetylight.ui.StartupHook"));
    }
}
