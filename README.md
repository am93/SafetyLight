# SafetyLight

SafetyLight is an Eclipse plug-in for IBM webMethods Designer 11.1 (Eclipse 4.25, Java 17). It shows a colour indicator (a
light plus text) for the environment (DEV, SIT, UAT, PROD, UNKNOWN) of the Integration Server that the active editor
belongs to, so that you notice before you edit something on PROD.

> **Status: early version 0.1.2-SNAPSHOT (toolbar widget reworked, not yet retested). Built and unit-tested, but never run inside Designer.** See
> [What is verified](#what-is-verified-and-what-is-not).

## How it works

Designer shows an open Integration Server element in an editor whose tooltip has the form
`<host>:<port>@<Package>/<namespace.path>:<name>`, for example `dev-is.example.test:6555@MyPackage/my.ns.pub:getThing`.
SafetyLight reads that tooltip (public Eclipse API only), extracts `host:port`, looks it up in **your mapping rules** and
shows the resulting environment. A server that no rule matches is shown as **UNKNOWN** (a warning colour), never as DEV.

- Active editor with a server: that server's environment.
- Active editor without a server (text editor, Welcome, ...): the last known state, always marked (text and a warning sign; the hatch was dropped with the native label), and never
  shown as a less critical environment than it could be. A last UAT/PROD keeps its colour with the text `PROD (last)`
  (shown even if "show text" is off). A last DEV/SIT/UNKNOWN is shown in the UNKNOWN warning style as `last: DEV`.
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
- **Colours** per environment (background and light; the text colour is chosen automatically for contrast).
- **Window title prefix** `[PROD] ` (default **off**, works in Designer 11.1 per user photo, see below; only a prefix SafetyLight added itself is ever removed) and **show text** next to the light.

The indicator menu (click or right-click): Auto detect, Manual DEV / SIT / UAT / PROD, Copy SafetyLight diagnostics,
Preferences.

## If the toolbar light is missing

The light is contributed to the main toolbar (`toolbar:org.eclipse.ui.main.toolbar`). Whether Designer's main toolbar hosts
such contributions is unverified. If it does not appear, open **Window > Show View > Other > SafetyLight > SafetyLight**: the
view shows the same light and text plus server and package, from the same state model.

### Toolbar sizing history (honest status)

Two custom-painted attempts failed in Designer: 0.1.0 showed a very wide, few-pixel-high bar; 0.1.1 (DPI-aware sizing and
toolbar re-layout) was clipped and about half as tall as the neighbouring toolbar buttons, with clipped text and a tiny light.
This version stops computing sizes: the indicator is a plain composite with ONE native label (text such as `● DEV`,
`● ⚠ PROD (last)`, `● DEV (manual) - active server is PROD`, ellipsized at 40 characters), with the environment colours,
a bold font and a small layout margin. SWT/Windows measure it with the real font and DPI. **All sizing is UNVERIFIED until you
report.** For ASCII-only symbols (`*`, `!`) add `-Dsafetylight.ascii=true` to `eclipse.ini` after `-vmargs`.

**If the size is still wrong:** click the indicator, choose **Copy SafetyLight diagnostics** and paste the text back together
with a screenshot and the Windows display scaling. The diagnostics now also contain the control chain from the label up to the
shell (class simple names, bounds, sizes), the label font height, display DPI, monitor zoom, the label's preferred size and
the bounds of the tool items next to it in the toolbar. They contain no host names, packages or other plug-ins' texts.

## What is verified and what is not

| Item | Level |
|---|---|
| Tooltip format `host:port@Package/ns:name` of the **flow editor** (from one real Designer sample) | VERIFIED (one sample) |
| Parser, mapping, resolver, colours, codec, cache, metrics (pure logic) | VERIFIED by unit tests |
| Build with JDK 17, Maven 3.9.11, Tycho 4.0.13; class files <= major 61 | VERIFIED by the build |
| Tooltips of other editor types (mapping, schema, document type, adapter, ...) | UNVERIFIED; unknown formats give "no server" |
| Window-title parsing (`Workspace - host:port@package/...`, user-reported) | UNVERIFIED, only a fallback when no editor is active |
| Toolbar control is detected and shown in Designer 11.1; `[DEV]` title prefix works (user photo) | USER-OBSERVED |
| 0.1.0 custom-painted toolbar sizing (very wide, few pixels tall) and 0.1.1 DPI-aware sizing (clipped, half height) | USER-OBSERVED as wrong; replaced |
| Native-label indicator (size, vertical centring, colours, `⚠`/`●` glyphs in Designer's font, dark theme, re-layout after text change) | UNVERIFIED (compile-checked; text/colour rules unit-tested) |
| Fallback view, preference page, menu, clipboard action | UNVERIFIED (compile-checked only) |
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
