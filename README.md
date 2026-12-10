# SafetyLight

SafetyLight is an Eclipse plug-in for IBM webMethods Designer 11.1 (Eclipse 4.25, Java 17). It shows a colour indicator (a
light plus text) for the environment (DEV, SIT, UAT, PROD, UNKNOWN) of the Integration Server that the active editor
belongs to, so that you notice before you edit something on PROD.

> **Status: early version 0.1.7-SNAPSHOT (toolbar reworked to a native command item, not yet retested). Built and unit-tested, but never run inside Designer.** See
> [What is verified](#what-is-verified-and-what-is-not).

## How it works

Designer shows an open Integration Server element in an editor whose tooltip has the form
`<host>:<port>@<Package>/<namespace.path>:<name>`, for example `dev-is.example.test:6555@MyPackage/my.ns.pub:getThing`.
SafetyLight reads that tooltip (public Eclipse API only), extracts `host:port`, looks it up in **your mapping rules** and
shows the resulting environment. A server that no rule matches is shown as **UNKNOWN** (a warning colour), never as DEV.

- Active editor with a server: that server's environment.
- Active editor without a server (text editor, Welcome, ...): the last known state, always marked (text and a warning sign; the hatch was dropped with the native label), and never
  shown as a less critical environment than it could be. A last UAT/PROD keeps its colour with the text `PROD (last)`
  (shown in the view even if "show text" is off). A last DEV/SIT/UNKNOWN is shown in the UNKNOWN warning style as `last: DEV`.
- Editor that looks like a server asset (tooltip contains `@`) but cannot be parsed: UNKNOWN (`UNKNOWN (unreadable)`).
- No server seen yet: `no server` (UNKNOWN).
- Manual override (menu): `PROD (manual)` etc. It never hides a more critical detected environment: with `Manual: DEV`
  on a PROD server the indicator shows `DEV (manual) - active server is PROD` in the PROD colours.
- UNKNOWN is drawn in purple with white text, a deliberate warning style.

## Installation

1. Build (see [BUILD.md](BUILD.md)) or download the CI artifact `SafetyLight_<version>.zip`.
2. Help > Install New Software > Add > Local... and select `SafetyLightRepository/target/repository` (or Archive... and the
   zip). Untick "Group items by category", tick SafetyLight, finish, restart.
3. Uninstall: Help > About > Installation Details > select SafetyLight > Uninstall.

## Configuration

Preferences > SafetyLight:

- **Mapping rules** (table with Add / Edit / Remove / Up / Down). Kinds: `HOST_PORT` (exact `host:port`), `HOST` (any port) and
  `REGEX` (case-insensitive, must match the whole `host:port`). A `HOST` rule takes a host without port (a port is rejected).
  **All matching rules count and the most critical environment wins** (PROD > UAT > UNKNOWN > SIT > DEV); rule order does
  not matter. Duplicate or conflicting HOST/HOST_PORT keys are flagged in the page. At most 500 rules. The rule dialog validates live (including regexes) and has a "try it" field.
  Example rules (invented hosts): `HOST_PORT dev-is.example.test:5555 -> DEV`, `HOST uat-is.example.test -> UAT`,
  `REGEX prod-is-\d+\.example\.test:\d+ -> PROD`.
- **Default is no rules**: everything is UNKNOWN until you configure it (a hint is shown).
- **Colours are fixed, not configurable** (unreleased, after 0.1.5): DEV green, SIT pastel orange, UAT violet, PROD bright red, UNKNOWN neutral grey; each light has a darker shade of its own hue on the rim; lights that are off are dark grey. Old stored colour settings are ignored and removed on the next save.
- **Window title prefix** `[PROD] ` (default **off**, works in Designer 11.1 per user photo, see below; only a prefix SafetyLight added itself is ever removed) and **show text** next to the light in the SafetyLight view. The toolbar item always shows its short text (`DEV`, `PROD?`, `M:DEV`, `UNKNOWN`) next to the badge, whatever this setting says.

The toolbar item's menu (click it): Auto detect, Manual DEV / SIT / UAT / PROD, Remember toolbar position, Save toolbar position now, Copy SafetyLight diagnostics, Preferences.

### Keeping the toolbar where you dragged it (UNVERIFIED in Designer)

Eclipse never saves a toolbar that comes from `plugin.xml` (`persistState=false`), so after a restart it is put back at
its default place (`after=additions`). SafetyLight therefore remembers the position itself: at exit it stores the side of
the trim bar and the ids of the nearest toolbars before and after it (instance preferences, keys `toolbarPosition` and
`rememberToolbarPosition`), and moves the toolbar back right after startup, the same way a drag does. It is on by default;
untick **Remember toolbar position** in the item's menu to switch it off and forget the position. **Save toolbar position
now** stores it immediately (use it if the IDE may be killed instead of closed). "Lock the Toolbars" only prevents dragging
and does not keep a position. "Copy SafetyLight diagnostics" shows the current position, the stored one and the restore result.
Details and evidence: docs/DESIGN.md, "Toolbar position across restarts".

## The toolbar item (0.1.2, UNVERIFIED in Designer)

The indicator is a **native toolbar command item**, contributed like the Save or Debug buttons
(`toolbar:org.eclipse.ui.main.toolbar`, command `org.brlog.safetylight.indicator`, always-enabled handler). The toolbar sizes
it itself. Its icon is a generated horizontal semaphore, 64x16 (96x24 `@1.5x`, 128x32 `@2x`), with four lights left to right DEV, SIT, UAT, PROD: the light of the current environment is lit in its fixed colour (subtle gradient, darker rim), the other three are dark grey; UNKNOWN shows all four off. Transparent outside the lights; next to it the item text is `DEV`, `SIT`, `UAT`, `PROD` or `UNKNOWN`; stale states `PROD?`, `UAT?`, `DEV?` (last known server, the
active editor shows none); manual `M:DEV`; manual but a more critical server is active `PROD!`. The tooltip carries server,
package, environment and source. Clicking opens the menu at the mouse position. The semaphore is rasterised in software (no GC) and saved as PNG at 100 %, 150 % and 200 %. Before the first update the item shows the static all-off `semaphore.png` (it must be the wide size: the Windows toolbar fixes its image size on the first image, see docs/DESIGN.md).

**Three attempts with a custom control in the main toolbar failed in Designer 11.1 (Windows 11, high DPI):**
1. 0.1.0, painted `Canvas` control: a very wide bar only a few pixels high.
2. 0.1.1, DPI-aware computed size: clipped, about half as tall as the neighbouring buttons, text clipped, tiny light.
3. 0.1.2, native `Composite` + `Label`: only a narrow solid-colour line (about a third of a button's height), no text visible.

The diagnostics of attempt 3 gave the certain cause: the e4 renderer puts a control contribution into its own `ToolBar` that is
only 7 px high (`Label` 79x3, `Composite` 91x7, `ToolBar` 91x7 with one tool item, inside a 28 px trim row). Nothing a custom
control does can change that, so the main toolbar no longer hosts a control at all. Details: [docs/DESIGN.md](docs/DESIGN.md).

**0.1.3 result (user-reported):** the updater IS called (diagnostics: refreshes requested 1, `updateElement` calls 2, last icon
label `DEV`) and our code believed it had set the badge, but the toolbar item was **blank**. The cause is **not known**.
Hypotheses: (a) the generated image was empty or transparent (alpha-mask path), (b) the e4 bridge does not render an
`ImageDescriptor` built with `createFromImageDataProvider`, (c) the item has no text, so a failing icon leaves nothing, (d) the
item is not visible in that toolbar at all (even the static `light.png` was not reported as seen). Code review alone cannot
decide between them.

**Next attempt (UNVERIFIED):** the badge is now a plain, fully opaque SWT image (solid rectangle, 1 px darker border, centred
text, no alpha channel, no transparent pixel) passed through `ImageDescriptor.createFromImageData`, and the item also gets the text
(`DEV`, `PROD?`, ...) via `setText` with `mode="FORCE_TEXT"` in `plugin.xml`, so the state should be visible even if the icon is
not (the item may be wider because it can show icon and text). The view also shows the same badge image above the server line.
**Copy SafetyLight diagnostics** now also reports the last badge image (size, depth, alpha/transparentPixel presence, centre and
corner pixel colour, count of background-coloured pixels), whether `setIcon`/`setText`/`setTooltip` succeeded, the last error
(short) and the class name of the toolbar `UIElement`. If the item is still blank, send that text.

**0.1.4 cause found (from the Eclipse 4.25 sources, not yet confirmed in Designer):** the workbench bridge turns the icon given to
`setIcon` into an icon URI only for URL-backed descriptors (`MenuHelper.getIconURI`); our in-memory image descriptor became "no icon".
The badge is now written as a PNG file in the plug-in state area (`badges/`, owner-only, at most 40 files, plus an `@2x` variant) and
passed as a file URL. **Copy SafetyLight diagnostics** now also reports the icon route, the descriptor class, the icon URL (without its
path) and what the toolbar item itself holds (icon URI, whether the SWT item has an image, its size).

**Unverified:** whether Designer calls the updater and refreshes the item when the state changes (`IElementUpdater` on the main
toolbar), and how the badge looks at your zoom. **If the item shows only the default light icon, or does not change when you
switch editors:** click it (or use the view), choose **Copy SafetyLight diagnostics** and report the text. It now contains the
toolbar item state: last icon label, number of refreshes requested and number of `updateElement` calls (0 means Designer never
called the updater).

**Fallback:** **Window > Show View > Other > SafetyLight > SafetyLight**: a native label with the light and text plus server and
package, from the same state model (also not yet confirmed in Designer; its diagnostics include the control chain and sizes).
For ASCII-only symbols in that view (`*`, `!`) add `-Dsafetylight.ascii=true` to `eclipse.ini` after `-vmargs`.

## What is verified and what is not

| Item | Level |
|---|---|
| Tooltip format `host:port@Package/ns:name` of the **flow editor** (from one real Designer sample) | VERIFIED (one sample) |
| Parser, mapping, resolver, colours, codec, cache, metrics (pure logic) | VERIFIED by unit tests |
| Build with JDK 17, Maven 3.9.11, Tycho 4.0.13; class files <= major 61 | VERIFIED by the build |
| Tooltips of other editor types (mapping, schema, document type, adapter, ...) | UNVERIFIED; unknown formats give "no server" |
| Window-title parsing (`Workspace - host:port@package/...`, user-reported) | UNVERIFIED, only a fallback when no editor is active |
| Detection works in Designer 11.1 (a control showed the state); `[DEV]` title prefix works (user photo) | USER-OBSERVED |
| Custom control in the main toolbar: 0.1.0 canvas (very wide, few px), 0.1.1 computed size (clipped, half height), 0.1.2 native label (7 px high toolbar, line only) | USER-OBSERVED as wrong; control path removed |
| Native command tool item with generated badge icon, `IElementUpdater` refresh on the main toolbar, badge rendering at the user's zoom | UNVERIFIED (compile-checked; badge text/width rules unit-tested) |
| Performance in Designer (0.1.2 run): 11 events, 3 parses, 7 cache hits, 7429 us total, avg 675 us/event | USER-OBSERVED, one data point |
| Fallback view (native Label panel), preference page, popup menu, clipboard action | UNVERIFIED (compile-checked only) |
| Re-applying the title prefix after the workbench resets the title | UNVERIFIED |
| Part activation / property events fire as expected for Designer's editors | UNVERIFIED |

## Limits

- Only the environment of the Integration Server of the **active editor** is known; there is no check against the server
  itself (no network access at all).
- The mapping is only as good as your rules. A wrong rule gives a wrong colour.
- Other editor types may use a different tooltip format and then show the last known state (marked as such), or UNKNOWN when
  their tooltip contains `@` but is not a server reference.
- The indicator is advisory; it does not block any action.

## Performance

Event driven only (part activation, bring-to-top, close, title property change); no polling, no timers, no start-up
activation (lazy bundle). Hand-written parser (no regex on the hot path), rules compiled once, immutable values, a 64-entry
LRU keyed by tooltip, and a repaint only when the state, colours or text flag changed. Settings are loaded and saved in
background jobs. Listeners are removed on dispose. See [docs/DESIGN.md](docs/DESIGN.md).

## More

[BUILD.md](BUILD.md) - [docs/DESIGN.md](docs/DESIGN.md) - [docs/SECURITY.md](docs/SECURITY.md) - [LICENSE](LICENSE) - [NOTICE](NOTICE)
