# SafetyLight design

## Evidence levels

- **VERIFIED (one sample):** for an open Integration Server flow service in webMethods Designer 11.1 the editor's
  `getTitleToolTip()` is `<host>:<port>@<Package>/<ns.path>:<name>`; the editor input class is
  `com.softwareag.is.ui.navigator.input.ISAssetEditorInput`, not a workspace file. SafetyLight does not depend on that class.
- **USER-REPORTED, UNVERIFIED:** the window title contains the same text (`Workspace - host:port@package/...`).
- **USER-OBSERVED (photo, Designer 11.1, Windows 11, high DPI):** the toolbar control is detected and shown, and the `[DEV]`
  window-title prefix works. The first toolbar version was sized wrongly: a very wide, only a few pixels tall bar with tiny,
  clipped text. The sizing described under "DPI-aware sizing" is the fix and is itself **UNVERIFIED** until retested.
- **UNVERIFIED:** everything else that runs inside Designer: painting details, event behaviour, view, preference page,
  behaviour of other editor types.

## Packages

| Package | Content | SWT-free, unit-tested |
|---|---|---|
| `model` | `Environment` (severity order DEV 0 < SIT 1 < UNKNOWN 2 < UAT 3 < PROD 4), `ServerRef`, `SafetyState`, `Source`, `ManualOverride` | yes |
| `parse` | `TooltipParser` (single pass, no regex), `TooltipCache` (bounded LRU) | yes |
| `mapping` | `MappingRule`, `MappingRuleSet` (compiled once, ReDoS step budget), `GuardedCharSequence` | yes |
| `settings` | `ColorProfile`, `Contrast`, `Settings`, `SettingsCodec` | yes |
| `state` | `Detection`, `StateResolver` (pure), `SafetyService` (per-window state + listeners) | yes |
| `metrics` | `Metrics` counters and diagnostics text | yes |
| `ui` | `WindowTracker`, `WindowRegistry`, `SettingsStore`, `IndicatorCanvas`, `IndicatorControl`, `SafetyView`, `SafetyPreferencePage`, `RuleDialog`, `TitlePrefix`, `Actions` | only static helpers of `TitlePrefix` |

## Flow

1. `IndicatorControl` (toolbar) or `SafetyView` asks `WindowRegistry` for the per-window `SafetyService`. The first request
   creates a `WindowTracker` for that window (state is per window; multiple windows are independent) and starts a background
   job that loads the settings.
2. `WindowTracker` implements `IPartListener2` (partActivated, partBroughtToTop, partClosed, partInputChanged) on the window's
   part service and an `IPropertyListener` (`PROP_TITLE`) on the active editor so tooltip changes are noticed. Views are
   ignored. The listeners are removed when the window closes or the bundle stops.
3. For an editor: `getTitleToolTip()` -> `TooltipCache` -> `TooltipParser` (only the first line is parsed, length capped).
   If the part tooltip has no `@`, the editor input's `getToolTipText()` is tried. If the tooltip contains `@` but cannot
   be parsed, the detection is `Detection.UNPARSEABLE` (UNKNOWN, never "last known"). Only when **no** editor is active at all, the window title is parsed as a last resort.
4. `StateResolver` turns (detection, last server state, manual override, rules) into a `SafetyState`. `SafetyService` notifies
   listeners only if the new state is not equal to the previous one.
5. `IndicatorCanvas` / `SafetyView` coalesce notifications into one `Display.asyncExec` and repaint only if something that is
   drawn changed. `TitlePrefix` (default OFF, unverified) sets `[ENV] ` on the shell text only when it is missing (one
   coalesced asyncExec per event; also on shell activation). It remembers the exact prefix it applied and removes only that
   string (when disabled or on dispose), never a foreign `[dev] ` / `[PROD] `.

## Rules and states

Mapping precedence: **among all matching rules (exact `host:port`, host, regex) the most critical environment wins**
(severity DEV < SIT < UNKNOWN < UAT < PROD); order and kind do not matter, so a broad rule can never mask a more critical
specific one. Duplicate or conflicting `host:port` / host keys are reported as warnings in the preference page (the more
critical one is used). Regexes are case-insensitive, full match on `host:port`, and run on a `CharSequence` wrapper that
counts `charAt` calls (budget 20,000, sub-sequences share the budget); an exhausted budget, a `StackOverflowError` or any
runtime exception means "no match" for that rule and is counted (shown in the diagnostics). `HOST` rules must not contain a
port. Invalid rules are rejected with a message in the UI and skipped when decoding preferences (CRLF tolerated, at most 500
rules, the UI enforces the same cap). Unmapped is UNKNOWN.

State (safety principle: never display something as less critical than what could be active):
- server in editor -> its environment;
- editor tooltip contains `@` but is unparseable -> UNKNOWN, `UNKNOWN (unreadable)`;
- no server in editor -> last known server, stale: last UAT/PROD keeps its colour and is labelled `PROD (last)` (text always
  shown, hatched background); last DEV/SIT/UNKNOWN is shown in the UNKNOWN style as `last: DEV`;
- nothing ever seen -> `no server`;
- manual override -> the more critical of (override, detected environment of the active server); label `DEV (manual)` or,
  when the detected one is more critical, `DEV (manual) - active server is PROD` in the detected environment's style.
  Stale or manual states always show their text, whatever "show text" says.
UNKNOWN is a purple warning style with white text.

## DPI-aware sizing (UNVERIFIED in Designer)

Suspected cause of the squashed bar (HYPOTHESIS, not proven): the old `computeSize` used constants and an average-character
based width with a 22 character minimum, measured with the default font, and nothing re-laid out the toolbar item reliably;
the tool item therefore got a wrong width and a height that did not come from the real font. What is certain is only the
symptom in the photo.

Now `IndicatorCanvas.computeSize` measures with a `GC` using the font actually in use (bold), and `LabelLayoutMath` (SWT-free,
unit-tested) turns the measurements into sizes: height = max(font height + 2 x 4, 22) and width = padding + light + gap +
text extent + padding, all multiplied by a scale factor. The factor is `fontHeight / 16`, clamped to 1..4: it follows the font
the widget really uses, so it is right whether SWT autoscales (points) or reports raw pixels, and avoids scaling twice. Long
labels (`DEV (manual) - active server is PROD`) are capped at 30 average characters and ellipsized with `...` (the tooltip
keeps the full text). `IndicatorControl.computeWidth` returns the same preferred width for the toolbar item. When a state
change alters the preferred size, `apply()` updates the width of the hosting separator `ToolItem` (found by walking up to the
`ToolBar`) and calls `layout(true, true)` on the parent and `requestLayout()`, only if the size actually changed and never from
inside a layout pass. Painting uses `getClientArea()`, centres light and text vertically, fills the whole area with the
environment colour, draws the light with a 1 px outline, and uses the contrast text colour (stored colours below 4.5:1 are
replaced by black or white). Stale states keep the hatch. The fallback view uses the same canvas.

## Performance and robustness

Event driven, no polling or timers, lazy activation, no registry access, preferences loaded and flushed in background jobs
(`loaded` becomes true only after the read completed; the preference page loads synchronously, waits for a load in flight,
and `save` refuses when the load failed, so stored settings are never overwritten with defaults). Exceptions in event handlers are
caught and degrade to "no server" (stale); a short status without tooltip text is logged (max 5 per session).
`TooltipParserTest.sanityHundredThousandParsesAreFast` is a sanity check, not a benchmark.

## Known gaps

- If Designer's main toolbar does not host `toolbar:org.eclipse.ui.main.toolbar` controls, only the view is available.
- The window title may be reset by the workbench after our handlers ran; we re-apply on the next event or shell activation.
- `partClosed` cannot always tell which editor becomes active next; the editor reference is compared by identity and the
  closing editor is skipped, and the next `partActivated` corrects the state.
- Widgets may be disposed while an asynchronous update is queued; SWT exceptions in those paths are caught and ignored.
- `WindowTracker.start` registers the settings listener before reading the rules, so a load finishing in between is seen.
- The toolbar control binds only to its own window (`getWorkbenchWindow()`); without one it shows an empty label.
