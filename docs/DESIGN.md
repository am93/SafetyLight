# SafetyLight design

## Evidence levels

- **VERIFIED (one sample):** for an open Integration Server flow service in webMethods Designer 11.1 the editor's
  `getTitleToolTip()` is `<host>:<port>@<Package>/<ns.path>:<name>`; the editor input class is
  `com.softwareag.is.ui.navigator.input.ISAssetEditorInput`, not a workspace file. SafetyLight does not depend on that class.
- **USER-REPORTED, UNVERIFIED:** the window title contains the same text (`Workspace - host:port@package/...`).
- **USER-OBSERVED (photo, Designer 11.1, Windows 11, high DPI):** the toolbar control is detected and shown, and the `[DEV]`
  window-title prefix works. Two custom-painted toolbar versions were wrong: 0.1.0 was a very wide, only a few pixels tall bar;
  0.1.1 (DPI-aware sizing) was clipped, about half as tall as the neighbouring buttons, with a tiny light. The current native-label
  version (see "Native-label indicator") is **UNVERIFIED** until retested.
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
| `ui` | `WindowTracker`, `WindowRegistry`, `SettingsStore`, `IndicatorPanel`, `IndicatorText`, `LayoutDiagnostics`, `IndicatorControl`, `SafetyView`, `SafetyPreferencePage`, `RuleDialog`, `TitlePrefix`, `Actions` | static helpers of `TitlePrefix` and `IndicatorText` (text/colour rules) |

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
5. `IndicatorPanel` (toolbar and `SafetyView`) coalesce notifications into one `Display.asyncExec` and update the label only if text or colours
   changed. `TitlePrefix` (default OFF, unverified) sets `[ENV] ` on the shell text only when it is missing (one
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

## Native-label indicator (UNVERIFIED in Designer)

History, stated plainly: two custom-painting attempts failed in Designer. 0.1.0: the canvas showed as a very wide bar a few
pixels high. 0.1.1: `computeSize`/`computeWidth` from font metrics with a font-derived scale plus `ToolItem.setWidth` and a
parent relayout made it "even worse": from the user photo, CERTAIN: the green widget is a wide bar, clearly shorter than its
neighbouring toolbar buttons (roughly 60% of their height), the text is clipped top and bottom, and the light is tiny. The photo
cannot show why. HYPOTHESES only: the toolbar host (e4 tool control wrapper) fixes the item height itself and ignores or
overrides our preferred height, so hand-computed sizes cannot be right; hand-scaling may also double-scale on a hi-DPI monitor.

So there is no custom painting and no size arithmetic any more. `IndicatorPanel` is a plain `Composite` (GridLayout, margins
6 x 2 layout units, which SWT scales) holding ONE native `Label` (`SWT.CENTER`). The label text is built by the pure
`IndicatorText.build(state, showText, ascii)`: `●` (light), then `⚠` for stale or UNKNOWN states, then the state label
(ellipsized at 40 characters with `...`), e.g. `● DEV`, `● ⚠ PROD (last)`. With "show text" off only the light is shown, except for
stale and manual states. `-Dsafetylight.ascii=true` swaps the symbols for `*` and `!`; the words `(last)`, `(manual)`, `UNKNOWN`
come from the state label, so the state is unmistakable even if a glyph does not render. Background is the environment colour;
foreground the contrast-safe colour (stored colours below 4.5:1 are replaced by black or white); the font is the label's font
made bold, disposed with the widget. The hatch of stale states was dropped.

Layout: the label has `GridData(FILL, CENTER, grab, grab)`: horizontally it fills, vertically it is centred instead of filling,
because a native Windows label draws its text at the top of its client area, so a label stretched to a taller toolbar would
look top-aligned; the composite carries the same background, so the band still fills the host's full height. No `computeSize`,
`computeWidth` or `ToolItem.setWidth` overrides. After the text of an existing indicator changed, exactly one `requestLayout()`
runs from the UI-thread update (never inside a layout pass) so the host can recompute the native preferred width.

Diagnostics for the next iteration: "Copy SafetyLight diagnostics" appends `LayoutDiagnostics` output: control chain from label
to shell (class simple names, `getBounds()`, `getSize()`), label font height (points and GC metrics, pixels), `Display.getDPI()`,
`Monitor.getZoom()` (present in SWT 3.121 of Eclipse 4.25), the label's `computeSize(DEFAULT, DEFAULT)` and the bounds of the
sibling `ToolItem`s of the first `ToolBar` in the chain. No texts, tooltips, hosts or packages.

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
