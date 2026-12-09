package org.brlog.safetylight.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.brlog.safetylight.model.Environment;
import org.brlog.safetylight.model.SafetyState;
import org.brlog.safetylight.model.ServerRef;
import org.brlog.safetylight.model.Source;
import org.junit.jupiter.api.Test;

class TitlePrefixTest {
    @Test
    void stripOnlyTheExactPrefixWeApplied() {
        assertEquals("Workspace - X", TitlePrefix.strip("[PROD] Workspace - X", "[PROD] "));
        assertEquals("Workspace - X", TitlePrefix.strip("[UNKNOWN] Workspace - X", "[UNKNOWN] "));
        // foreign prefixes and a different applied prefix are never touched
        assertEquals("[PROD] Workspace", TitlePrefix.strip("[PROD] Workspace", null));
        assertEquals("[dev] Workspace", TitlePrefix.strip("[dev] Workspace", "[DEV] "));
        assertEquals("[PROD] Workspace", TitlePrefix.strip("[PROD] Workspace", "[UAT] "));
        assertEquals("[Foo] Workspace", TitlePrefix.strip("[Foo] Workspace", "[PROD] "));
        assertEquals("Workspace", TitlePrefix.strip("Workspace", "[PROD] "));
        assertEquals("", TitlePrefix.strip(null, "[PROD] "));
        assertEquals("[PROD]", TitlePrefix.strip("[PROD]", "[PROD] "));
        assertEquals("[PROD] x", TitlePrefix.strip("[PROD] [PROD] x", "[PROD] "));
    }

    @Test
    void prefixOnlyWhenSomethingIsKnown() {
        assertNull(TitlePrefix.prefixFor(SafetyState.NO_SERVER));
        ServerRef s = new ServerRef("a.example.test", 1, "P", "");
        assertEquals("[PROD] ", TitlePrefix.prefixFor(new SafetyState(Environment.PROD, s, false, false, "PROD", Source.EDITOR)));
        assertEquals("[TEST] ", TitlePrefix.prefixFor(new SafetyState(Environment.TEST, null, false, true, "TEST (manual)", Source.MANUAL)));
    }
}
