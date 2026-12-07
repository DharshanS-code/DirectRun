# Dusk — design record

**Hallmark · v2.0.0 · app: DirectRun Android · theme: Dusk (by request)**

Dusk is a native Compose translation of the Dusk material: slate paper, smoked
glass with a lit top edge, bone wells, Wix Madefor Display and Text, one
periwinkle signal and one apricot. It is a material, not a layout: screens keep
their existing jobs and routing.

## Picks

- **Shape** · Mast and ledger. The home screen opens with the product sentence
  and two actions, then reads the device like a ledger: tally rows, ruled
  details, one glass panel per idea.
- **Theme** · Dusk, by request. Dark slate paper (`#0E1017`), glass surfaces at
  58% over paper with a 1dp lit top edge, no blur claim. Periwinkle
  (`#A0B0F4`) is the only signal; apricot (`#F4BA87`) marks warnings; Dusk rose
  (`#C882C2`) marks refusal and deletion.
- **Chrome** · No app bar on tabs. Each tab has a small header line over
  status-bar inset; overlays use a 58dp back row with a hairline. The bottom bar
  is a wordless icon and label row with a 16 × 2dp underline marker, not a pill
  or a floating bar.
- **Hero** · Home opens on the sentence "Inspect first. Never pretend." at
  display size, one line of body, and Analyze EXE / Run EXE. The first screen is
  only the first screen: the hero carries no card.
- **Signature** · The tally ledger. Counts and storage sit as right-aligned
  tabular figures over hairlines, so the device reads like a statement rather
  than a dashboard of tiles.
- **Sections** · Home (mast, hero, tally ledger, capability ledger, recent
  inspections, device snapshot, reality check). Library (search, ruled filters,
  ruled rows). Runtime (import hero, storage ledger, no-engine notice, package
  cards, format list). Settings (application, storage, execution engine, data
  and privacy, device, safety, roadmap). Overlays: inspecting, analysis with
  four ruled tabs, run readiness with the engine plan, device report.
- **Material** · Real: the parser's own counts, the Rust loader's layout report,
  the dry-run image report, package bytes, device report values, the Rust host
  probe. Absent by rule: no invented compatibility percentage, no testimonials,
  no logos, no benchmark, no fabricated execution result. The app holds only the
  INTERNET permission, used for a user-initiated HTTPS package download; there
  is no telemetry or background request.
- **Sweep** · `sloplint` does not parse Kotlin (waived above). GitHub Actions
  run 47617224830 passed `native-tests`, `rust-engine` (21 tests, including
  fifteen loader and mapper tests) and `android`; the APK artifact contains
  `libdirectrun_engine.so` with `nativeProbe`, `nativePlan`, `nativeLoad` and
  `nativeDryRun` exported.

## The Floor, as it applies to a native app

Hallmark's Floor is written for CSS. These rules are applied as written:

- Every colour is declared once in `ui/Theme.kt` (`object Dusk`) and read through
  `MaterialTheme` or `Dusk`. No literal colour in a screen.
- No `transition: all` equivalent: the only motion is one 520ms fade and rise in
  `Reveal`, and it is skipped when the system animator scale is zero
  (`rememberReducedMotion`).
- Nothing animates size or position; `Reveal` animates alpha and translation.
- No one italic word inside a roman heading. No eyebrow, no tracked capitals:
  labels are the text face, one step smaller, sentence case.
- No middle-dot meta strings, no arrows glued to link text, no decorative status
  dots. Status is a 6dp dot beside a sentence-case word.
- No purple-to-blue gradient, no card inside a card, no emoji icon, no drawn
  browser or OS window.
- The hero's headline, sentence and actions fit on the first screen at phone
  size.
- About 80 words per screen outside lists and detail tables.
- No invented metric, quote, logo or case-study count.

Waived because the target is native Compose, not a web page:

- **Stamp, tokens stylesheet, sloplint and the `:root` rule** — Hallmark's
  software checks (`sloplint.mjs`, CSS stamp) do not parse Kotlin. This document
  is the stamp. Tokens live in the Kotlin object above.
- **`overflow-x: clip` / `minmax(0, 1fr)` / CSS grid rules** — no CSS box model.
  The equivalent is `LazyColumn` rows with `weight`, ellipsis and bounded text.
- **`:focus-visible` authoring** — Material 3 supplies focus, ripple and
  accessibility semantics. Every custom control (`RuledTabs`, tab bar,
  `ClickableRow`) uses `selectable`/`clickable` with a role.
- **80-word hero / container cap** — text runs full-width at a 20dp gutter,
  which is the platform convention; the hero is held to a headline, one
  sentence and two actions.

## Type

- Display and titles: Wix Madefor Display, weight 500, bundled in
  `res/font/wix_display_medium.ttf`. Negative tracking at display sizes only.
- Body, labels and values: Wix Madefor Text regular/medium, bundled.
- Figures in ledger and tally rows use `tnum` (`TabularFigures`).
- Monospace is used only where the material is an address, a section name or a
  machine value — never for labels.
- Base body size is 16sp; the smallest label is 12sp.

## What to replace first

The screens are built to receive real material but ship without it. In priority
order: a device screenshot of a real inspection for the README and store page; a
recorded pass on a physical, unrooted ARM64 device; a signed runtime package
from a real build. No placeholder is presented as proof.
