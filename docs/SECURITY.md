# SafetyLight security notes

SafetyLight only reads the tooltip of the active editor (public Eclipse API) and shows a coloured indicator. This is what it
does and does not do. These statements describe the source code of this repository; they are not an external audit.

- **No network.** No `java.net` use, no sockets, no HTTP, no DNS lookups, no update check, no telemetry. Host names found in
  tooltips are only compared with the user's rules as text; they are never resolved or contacted.
- **No processes.** No `Process`/`ProcessBuilder`/`Runtime.exec`.
- **No reflection into Designer.** There is no `Require-Bundle` or `Import-Package` on `com.softwareag.*` or `com.wm.*`, no
  `Class.forName` on Designer classes and no reflective access. Only `IEditorPart.getTitleToolTip()`,
  `IEditorInput.getToolTipText()` and the window title (`Shell.getText()`) are read.
- **No Designer settings, no credentials.** SafetyLight does not read Designer or Integration Server preferences, secure
  storage or passwords, and never handles credentials.
- **Storage.** The only data written are four keys in SafetyLight's own node of the instance preferences
  (`org.brlog.safetylight`): `rules`, `colors`, `titlePrefix`, `showText`. Rules contain host names / patterns the user typed.
- **Input handling.** The tooltip parser is a hand-written single pass without regular expressions, caps the input at 1024
  characters (parsing only the first line) and rejects control characters. User regular expressions are compiled once, limited to 256 characters, matched
  with full-match semantics against `host:port` only (at most about 260 characters) and aborted after a step budget
  (ReDoS guard); an aborted rule (budget, stack overflow or runtime exception) counts as "no match" and is counted.
- **Data at rest and on screen.** The rules (real host names) live in the workspace preferences file
  `.metadata/.plugins/org.eclipse.core.runtime/.settings/org.brlog.safetylight.prefs` and are included by Eclipse
  "Export Preferences". The indicator tooltip shows host:port and package on hover (visible when sharing the screen).
- **Logging and clipboard.** Failures are logged as a short status with the exception class only, never with tooltip text, and
  at most five entries per session. "Copy SafetyLight diagnostics" copies counters, timings, the environment, the label, the
  flags and the rule count; it contains no host names, ports, package names or tooltips.
- **Clipboard/UI display.** The indicator tooltip shows server and package locally in the workbench; it is not transmitted.
