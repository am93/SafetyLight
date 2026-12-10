# SafetyLight design

## Evidence levels

- **VERIFIED (one sample):** for an open Integration Server flow service in webMethods Designer 11.1 the editor's
  `getTitleToolTip()` is `<host>:<port>@<Package>/<ns.path>:<name>`; the editor input class is
  `com.softwareag.is.ui.navigator.input.ISAssetEditorInput`, not a workspace file. SafetyLight does not depend on that class.
- **USER-REPORTED, UNVERIFIED:** the window title contains the same text (`Workspace - host:port@package/...`).
- **USER-OBSERVED (photos and diagnostics, Designer 11.1, Windows 11, high DPI):** detection works and the `[DEV]`
  window-title prefix works. Three custom-control toolbar versions failed (see "Toolbar: history and root cause"). The
  replacement, a native command tool item with a generated badge icon, is **UNVERIFIED** until retested.
- **VERIFIED root cause (diagnostics from 0.1.2, zoom 100, DPI 96):** the toolbar host of a control contribution is 7 px high.
- **USER-OBSERVED performance (same run):** 11 events, 3 parses, 7 cache hits, 7429 us total handling (avg 675 us/event).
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
| `ui` | `WindowTracker`, `WindowRegistry`, `SettingsStore`, `IndicatorHandler` (command handler + `IElementUpdater`), `IndicatorCommand`, `BadgeText` (SWT-free), `BadgeImages` (SWT renderer), `IndicatorPanel` (view only), `IndicatorText`, `LayoutDiagnostics` (view only), `SafetyView`, `SafetyPreferencePage`, `RuleDialog`, `TitlePrefix`, `Actions` | static helpers of `TitlePrefix`, `IndicatorText`, `BadgeText` (text/width/scale rules) |

## Flow

1. `IndicatorHandler.updateElement` (toolbar item) or `SafetyView` asks `WindowRegistry` for the per-window `SafetyService`. The first request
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
5. `SafetyView` (via `IndicatorPanel`) coalesces notifications into one `Display.asyncExec` and updates its label only if text or colours
   changed. The toolbar item: the tracker's state/settings listener calls `IndicatorCommand.requestRefresh` (coalesced, one
   asyncExec per window, skipped when the item's signature label+colours+tooltip is unchanged), which calls
   `ICommandService.refreshElements(commandId, null)`; Designer then calls `updateElement` again. `TitlePrefix` (default OFF, unverified) sets `[ENV] ` on the shell text only when it is missing (one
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
  shown); last DEV/SIT/UNKNOWN is shown in the UNKNOWN style as `last: DEV`;
- nothing ever seen -> `no server`;
- manual override -> the more critical of (override, detected environment of the active server); label `DEV (manual)` or,
  when the detected one is more critical, `DEV (manual) - active server is PROD` in the detected environment's style.
  Stale or manual states always show their text in the SafetyView label, whatever "show text" says. The toolbar item always shows its short text (`BadgeText.label`, never blank: `DEV`, `PROD?`, `M:DEV`, `UNKNOWN`) and is never affected by "show text"; that setting only controls the label in the SafetyView (0.1.4: re-verified, it never touched the toolbar item or the window title).
UNKNOWN is a purple warning style with white text.

## Toolbar: history and root cause

Three attempts with a custom control in the main toolbar (`WorkbenchWindowControlContribution`) failed in Designer:
1. 0.1.0, painted `Canvas`: showed as a very wide bar a few pixels high.
2. 0.1.1, `computeSize`/`computeWidth` from font metrics with a font-derived scale, `ToolItem.setWidth` and a parent relayout:
   clipped, roughly 60% of the neighbouring button height, text clipped top and bottom, tiny light.
3. 0.1.2, plain `Composite` (GridLayout) with ONE native `Label`: only a narrow solid-colour line, no text visible at all.

**Root cause (CERTAIN, from the diagnostics of attempt 3, zoom 100, DPI 96).** Control chain bounds (x,y,w,h):
`Label` 6,2,79,3 (its `computeSize` is 33x15, so the label wanted 15 px but got 3), `IndicatorPanel`/`Composite` 91x7, host
`ToolBar` 5,0,91,7 with a single `ToolItem #0` 0,0,91,7 (the one hosting our control), then `ImageBasedFrame` 96x7, then the
trim `Composite` 1924x28, `Shell` 1940x1100. So the e4 renderer hosts a control contribution in its own `ToolBar` holding one
separator-like `ToolItem`; that `ToolBar` is only 7 px high (the width follows our preferred width, the height does not)
inside a 28 px trim row. No size we compute inside the control can change this; this also explains attempts 1 and 2.
(HYPOTHESIS only: why the host chooses 7 px, e.g. a separator-height item.)

**New approach (UNVERIFIED).** No control in the main toolbar. A native command item, contributed like Save/Debug:
`menuContribution` at `toolbar:org.eclipse.ui.main.toolbar` with `<toolbar id="org.brlog.safetylight.toolbar">` containing
`<command commandId="org.brlog.safetylight.indicator" style="push" icon="icons/light.png">`; the command is defined in
`org.eclipse.ui.commands`, the handler `IndicatorHandler` registered through `org.eclipse.ui.handlers` without `enabledWhen`
and with the default `isEnabled() == true` (a push command without an enabled handler would show disabled). `execute` opens a
popup `Menu` (Auto, Manual DEV/SIT/UAT/PROD, Copy diagnostics, Preferences) at `Display.getCursorLocation()` and disposes it
after hide. `updateElement(UIElement, Map)` finds the window through `element.getServiceLocator().getService(IWorkbenchWindow)`
(fallback: the only window; never a guess among several), sets the icon (badge) and the tooltip (same text as before).

**Badge** (`BadgeText` pure, `BadgeImages` SWT). Text: `DEV|SIT|UAT|PROD|UNKNOWN`; stale `<env>?` (`PROD?`, `UAT?`, `DEV?`, `UNK?`);
manual `M:<env>`; manual with a more critical active server `<env>!`; at most 7 characters. Logical height 16 (as standard
toolbar icons), width `max(36, 6 * chars + 12)` (54 for 7 characters). The image is an `ImageDescriptor` from an
`ImageDataProvider`: for a requested zoom it draws at logical size with a `GC` (rounded rectangle fill in the environment
colour, 1 px outline at 60% brightness, bold system font, 7 pt shrinking to 6 and 5 pt until the text fits, text in the
contrast-safe foreground), reads `Image.getImageData(zoom)` (pixel size = logical * zoom / 100, scaled if SWT returned another
size) and applies an alpha channel from an anti-aliased mask drawing for transparent rounded corners. Images, GCs, fonts and
colours are disposed immediately; only `ImageData` is returned. Descriptors are cached in a 32-entry LRU keyed by (label,
background, foreground), so state changes reuse them. The font is specified in points (SWT's FontData API), about 9.3 px at 7 pt
and 100 %, scaled by SWT with the zoom.

Unverified: that Designer's e4 toolbar calls `IElementUpdater` for the item and honours a changed icon on `refreshElements`;
that the handler is instantiated lazily early enough (the first `updateElement` also creates the per-window tracker, so
detection and the title prefix start with it; if the updater never runs, only opening the view starts them); the look of the
badge at the user's zoom and that `getImageData(zoom)` works for non-native zooms. The diagnostics report last icon label,
refreshes requested and `updateElement` calls.

**0.1.3 field result and 0.1.4 change (UNVERIFIED).** In Designer 11.1 (Eclipse 4.25, zoom 100, 96 DPI) the item was blank
although the diagnostics showed `updateElement` calls 2 and last icon label `DEV`: the updater runs and our code believes the icon
was set, yet nothing is visible. Cause UNKNOWN. Hypotheses: (a) the image was empty/transparent (the alpha mask path;
`transparentPixel`/alpha misuse), (b) the e4 bridge does not render an `ImageDescriptor` created via
`createFromImageDataProvider`, (c) no text, so a failed icon is invisible, (d) the item is hidden/zero-width in that toolbar
(the static `light.png` was not confirmed visible either). The code review finds nothing certain: the alpha code is plausible, so
(a) is possible but not proven; (b) and (d) are not decidable without running Designer.
Changes: `BadgeImages` now draws an opaque image only (fill, 1 px border at 60% brightness, text with `drawString(..., true)`
over the fill, shrink loop 9..4 pt using real `textExtent` against the image size minus border) directly at device pixel
size (`BadgeText.zoomFromDpi(display DPI)`, 100 fallback), explicitly clears alpha/transparentPixel/mask, and returns
`ImageDescriptor.createFromImageData`; the LRU cache (32) is kept and all SWT resources are disposed. `IndicatorHandler` also calls
`setText(label)` and each of `setIcon`/`setText`/`setTooltip` is wrapped separately, recording success or the short error in
`Metrics`. `plugin.xml` sets `mode="FORCE_TEXT"` on the command (the constant `MODE_FORCE_TEXT` and the string exist in
`org.eclipse.ui.workbench` 3.126; the exsd schema itself was not inspected). Diagnostics gained the image line, the updater
outcome line and the `UIElement` class name. `SafetyView` shows the same image in an SWT `Label`. A device zoom other than 100 gets a
larger pixel image used as a 100 % image (no per-zoom provider), which may look too large at 125%+; accepted for this diagnosis step.

**0.1.4 root cause of the invisible icon (found in the 4.25 sources/bytecode, UNVERIFIED in Designer until retested).**
`UIElement.setIcon(desc)` of a menuContribution item is implemented by `SlaveCommandService$1.setIcon`, which does
`item.setIconURI(MenuHelper.getIconURI(desc, context))` (org.eclipse.ui.workbench 3.126). In 4.25 `MenuHelper.getIconURI(ImageDescriptor,
IEclipseContext)` maps only descriptors whose class name ends with `URLImageDescriptor`, `DeferredImageDescriptor` or
`FileImageDescriptor` (private fields read by reflection), otherwise `IAdaptable` to URL/URI, and returns **null** for anything else.
`ImageDescriptor.createFromImageData` (`ImageDataImageDescriptor`) is none of these, so `iconURI` became null and
`AbstractContributionItem.updateIcons` (renderers.swt) set an empty image. `setIcon` succeeded without error, the static
`plugin.xml` icon was overwritten by the null on the first update, and text (`setLabel`) was unaffected: exactly the symptoms. The renderer
only ever reads `MToolItem.getIconURI()` (and the transient `e4_disabled_icon_image_key`).
Fix: `BadgeImages` writes each badge as a PNG into `<state location>/badges/badge-<sha256 prefix>.png` (+ `@2x.png`, which
`URLImageDescriptor` picks on high-DPI displays) and returns `ImageDescriptor.createFromURL(file URL)`, so the standard path produces
a `file:` icon URI. `BadgeFiles` (SWT-free, unit-tested) does the hashing, atomic temporary-file write, owner-only permissions
(POSIX where available) and an LRU bound of 40 files; the cache is regenerated if a file vanishes. Colours stay user-configurable
(the key contains label and colours). If the file cannot be written the `ImageData` descriptor is returned as a last resort and the
reason is recorded. Diagnostics now show the icon route (file URL / image-data fallback), the descriptor class, the URL without its path, and
a probe of the e4 `MToolItem` (iconURI, SWT image present, text, item bounds; `ToolItemProbe`, only on "Copy diagnostics", through the
public model API; `org.eclipse.e4.ui.model.workbench` and `org.eclipse.e4.ui.workbench` were added as **optional** `Require-Bundle`).
Other hypotheses are covered by the same change: the static `icon="icons/light.png"` stays as the initial icon, the text is always set.

**Fallback:** `SafetyView` (Window > Show View > SafetyLight) keeps the native `Label` panel (`IndicatorPanel`, text such as
`● DEV`, `● ⚠ PROD (last)`); also not yet confirmed in Designer. Its diagnostics (`LayoutDiagnostics`: control chain, font
height, DPI, monitor zoom, preferred size) are appended only when copied from the view's menu, to confirm its sizing later.

## Performance and robustness

Event driven, no polling or timers, lazy activation, no registry access, preferences loaded and flushed in background jobs
(`loaded` becomes true only after the read completed; the preference page loads synchronously, waits for a load in flight,
and `save` refuses when the load failed, so stored settings are never overwritten with defaults). Exceptions in event handlers are
caught and degrade to "no server" (stale); a short status without tooltip text is logged (max 5 per session).
`TooltipParserTest.sanityHundredThousandParsesAreFast` is a sanity check, not a benchmark. First real data point (Designer 11.1, 0.1.2 run): 11 events, 3 tooltip parses, 7 cache hits, 7429 us total handling, avg 675 us/event.

## Known gaps

- If Designer does not update the command item (diagnostics show 0 `updateElement` calls), only the static icon or the view is available.
- `refreshElements` refreshes the item of every window; each window's updater call reads its own state.
- The window title may be reset by the workbench after our handlers ran; we re-apply on the next event or shell activation.
- `partClosed` cannot always tell which editor becomes active next; the editor reference is compared by identity and the
  closing editor is skipped, and the next `partActivated` corrects the state.
- Widgets may be disposed while an asynchronous update is queued; SWT exceptions in those paths are caught and ignored.
- `WindowTracker.start` registers the settings listener before reading the rules, so a load finishing in between is seen.
- The toolbar item binds to the window of its `UIElement`; the popup menu to the active window of the command event.
