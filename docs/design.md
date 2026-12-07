# Design system: glass

The app answers one question first: **where do I need to be next, and has anything changed?** The look is a near-black or white base, a marigold accent, and "liquid glass" surfaces that float over a faint ambient glow. Content is grouped and calm. Floating glass (the tab bar, the menu, toasts) carries the navigation, and the Upcoming slot card is the one panel that stands out.

## Identity

- **Look.** Near-black base `#09090B` in dark, white in light. Marigold accent (the default colour theme). Glass surfaces over two slow glows.
- **Light and dark**, following the System / Light / Dark setting in Settings, Appearance (`GiuTheme(darkTheme, spec)`). A colour theme changes only the accent; see Colour themes.
- **Marigold** is `#F6B520` in dark and `#EAB308` in light. It fills buttons, pills and icons. Small marigold text uses `signalText` instead (`#8A5A00` in light), so it stays readable.
- **Poppins** throughout: Regular, Medium, SemiBold and Bold (the open-source Poppins family from Google Fonts; files in `core/ui/src/main/res/font/poppins_*`). Licence: `docs/licenses/OFL-Poppins.txt`.

## Colour themes

Settings, Appearance picks a colour theme. The colours live in `:core:model` (`app.giuportal.model.theme.Themes`: pure, unit tested, also read by the widget); `GiuTheme(darkTheme, spec)` turns them into the Material scheme and `GiuExtendedColors`.

- **Marigold is the default and is the original palette, value for value** (the tables below). `MarigoldUnchangedTest` compares every Material role and every extended token with a frozen copy of the pre-themes `Theme.kt`.
- **Presets:** Marigold, Ocean `#4DA3FF`, Indigo `#8B93FF`, Orchid `#D77BFF`, Rose `#FF7EB6`, Lime `#A3E635`, Lagoon `#2DD4E0`, Graphite `#B4B4BC`. **Custom** takes any accent (16 swatches or a hue slider). **Wallpaper colours** (Android 12+) take the accent from `system_accent1_200`. All three are derived the same way, so the wallpaper never decides readability.
- **What a theme changes:** primary / signal fills and their on-colour (black or white, whichever reads better; always black in dark), `signalText` and `boardAccent`, the primary container, the warm glow (the accent) and the cool glow (roughly the opposite hue, cyan where that would be a green), a 12% accent tint in the light glass border, and a 3.5% accent tint in dark surfaces and glass. Glass alphas, blur, shadows and Poppins stay.
- **What never changes:** danger, success, warning, info, the count badge red, Mail blue, the tertiary blue and the five session kinds. They mean the same thing in every theme. A custom accent is moved at least 20° off the danger and success hues.
- **Contrast is enforced, not hoped for.** In a derived theme every text colour (`onBackground`, `inkMuted`, `signalText`, `boardAccent`, `onBoard`, `onBoardMuted`) is pushed to 4.5:1 against every backdrop it can sit on: the base, the base under each glow centre, and card, board and chrome glass (blurred and solid) over each of those. On-colours are 4.5:1 on their fills. `ThemesTest` checks every preset, every swatch and 96 hues.

## Colour

All colours come from `MaterialTheme.colorScheme` or `GiuTheme.colors` (the `GiuExtendedColors` tokens). No screen hard-codes a hex value. The one exception is the count badge fill (`#DC2626`), which is set in `Glass.kt`.

### Material roles that matter

| Role | Light | Dark | Use |
|---|---|---|---|
| primary | `#EAB308` | `#F6B520` | Buttons, switches, selected pill, drawer dot |
| onPrimary | `#000000` | `#000000` | Text on marigold (black, not white) |
| primaryContainer / on | `#FFF3CD` / `#5C3D00` | `#3D2E0A` / `#FFE4A3` | Tonal containers |
| background / surface | `#FFFFFF` / `#FFFFFF` | `#09090B` / `#09090B` | Screen base and sheets |
| surfaceVariant / onSurfaceVariant | `#E9ECEF` / `#6C757D` | `#18181B` / `#A1A1AA` | Chips, fields |
| surfaceContainerLow / High | `#F8F9FA` / `#E9ECEF` | `#121212` / `#18181B` | Grouped containers |
| onBackground (ink) | `#212529` | `#FFFFFF` | Primary text |
| outline / outlineVariant | `#ADB5BD` / `#DEE2E6` | `#52525B` / `#27272A` | Hairlines |
| tertiary | `#2F6FC0` | `#3B82F6` | Secondary accent (blue) |
| error / errorContainer | `#DC3545` / `#F8D7DA` | `#EF4444` / `#4C1515` | Errors, destructive |
| scrim | 30% black | 70% black | Behind sheets and drawer |

### Extended tokens (`GiuExtendedColors`)

| Token | Light | Dark | Use |
|---|---|---|---|
| inkMuted | `#6C757D` | `#A1A1AA` | Supporting text, unselected tab icons |
| inkFaint | `#8A9199` | `#71717A` | Disabled labels and the sheet grab handle only |
| signalText | `#8A5A00` | `#F6B520` | Small marigold text: selected tab, drawer accent, sheet title, links |
| signal / onSignal | `#EAB308` / `#000000` | `#F6B520` / `#000000` | "Now" and "soon" pills, solid |
| danger | `#DC3545` | `#EF4444` | Errors, destructive |
| success | `#198754` | `#10B981` | Confirmations |
| warning | `#C2570C` | `#F59E0B` | Warnings |
| info | `#0D6EFD` | `#3B82F6` | Info notices |
| board / onBoard / onBoardMuted | `#B3FFFFFF` / `#212529` / `#6C757D` | `#99121212` / `#FFFFFF` / `#A1A1AA` | Upcoming-slot panel (glass) |
| boardAccent | `#8A5A00` | `#F6B520` | Slot number and border on the board panel |
| lecture / tutorial / lab / other | `#8A5A00` / `#0D6EFD` / `#198754` / `#6C757D` | `#F6B520` / `#3B82F6` / `#10B981` / `#A1A1AA` | Session-kind fills |
| onLecture / onTutorial / onLab / onOther | white / white / white / white | black / white / black / black | Text on session fills |
| brandOrange / brandRed / mailBlue | `#EAB308` / `#DC2626` / `#2F6FC0` | `#F6B520` / `#DC2626` / `#2F6FC0` | Brand and quick-link accents |
| glassFill | `#B3FFFFFF` | `#99121212` | Glass card tint |
| glassChrome | `#99FFFFFF` | `#A618181B` | Floating chrome tint (blur available) |
| glassChromeSolid | `#EBFFFFFF` | `#EB18181B` | Floating chrome tint (no blur) |
| glassBorder | `#DEE2E6` | `#1AFFFFFF` | Hairline border |
| glassHighlight | `#CCFFFFFF` | `#24FFFFFF` | Top rim light |
| glassShadow | `#24000000` | `#66000000` | Soft shadow |
| glowWarm / glowCool | `#33F6B520` / `#263B82F6` | `#2EF6B520` / `#223B82F6` | Ambient glows |

Session kinds are always paired with their text label. The Lab (green) and Other (grey) kinds sit next to each other in light, so the label carries the difference.

### Rules

- **Text on fills.** Text on marigold is black. Text on blue, green, red and grey fills is white. Text on the page background is ink.
- **Marigold is for non-text in light mode.** `#EAB308` is never text on white. Use `signalText` for marigold words.
- **Signal is rationed.** Only for a slot running now, a slot starting within 15 minutes, an exam within 3 days, attendance warnings. Never decoration.
- **Danger is for errors and destructive actions only.** Always with an icon or a message, never colour alone.
- **Glass tints, not solid cards.** Cards separate from the background by a translucent fill, a hairline border and the top rim light.

### Contrast checked (WCAG ratios)

Each ratio is computed from the exact token values. Glass rows use the worst case: the glass fill sitting over the brightest glow centre (warm glow over the base, then the glass tint on top).

| Pair | Light | Dark |
|---|---|---|
| ink on background | 15.43 | 19.90 |
| inkMuted on surface | 4.69 | 7.76 |
| signalText on surface | 5.93 | 10.94 |
| black on primary (button labels) | 10.95 | 11.55 |
| danger on surface | 4.53 | 5.29 |
| success on surface | 4.53 | 7.84 |
| info on surface | 4.50 | 5.41 |
| warning on surface | 4.50 | 9.26 |
| ink on glass card (worst) | 14.88 | 17.17 |
| inkMuted on glass card (worst) | 4.52 | 6.70 |
| inkMuted on glass chrome (worst) | 4.47 | 6.50 |
| signalText on glass card (worst) | 5.72 | 9.44 |
| signalText on glass chrome (worst) | 5.65 | 9.16 |
| Lecture label (white on light / black on dark) | 5.93 | 11.55 |
| Tutorial label (white on light / white on dark) | 4.50 | 3.68 |
| Lab label (white on light / black on dark) | 4.53 | 8.28 |
| Other label (white on light / black on dark) | 4.69 | 8.19 |
| White on count badge `#DC2626` | 4.83 | 4.83 |

**Known gaps.**
- The Tutorial label in dark (white on `#3B82F6`, 3.68) is below 4.5:1 for small text. Fix before relying on it.
- `inkFaint` is 3.19 (light) and 4.12 (dark) on surface, so it is for disabled labels and the grab handle only, never for text someone must read.
- `inkMuted` on the light chrome is 4.47 at worst, just under 4.5. Chrome uses it only for icons, which need 3:1.
- Measured with the full backdrop set used for derived themes (`ThemesTest`), Marigold light `inkMuted` is 4.37 on chrome over the cool glow, and 4.15 / 3.94 straight on the background under the warm / cool glow centre. Kept as is, because Marigold must look exactly as before; the derived themes have no such gaps.

## Glass and depth

Glass is a `GlassLook` (fill, border, highlight, shadow, elevation, blur) applied with `Modifier.glass(shape, look)`. The four looks are:

| Look | Fill | Border | Shadow / elevation | Blur | Used by |
|---|---|---|---|---|---|
| card | `glassFill` (light 70%, dark 60%) | `glassBorder` | light `#24000000` / 6dp; dark none | none | ListGroup, SectionCard, SegmentedPills, PillChip |
| button | `glassFill` | `glassBorder` | `glassShadow` / 8dp | none | GlassIconButton (header, sheet close) |
| chrome | `glassChrome` (blur) or `glassChromeSolid` (no blur) | `glassBorder` | `glassShadow` / 18dp | 24dp | Tab bar, drawer, toasts, dialog and sheet overlay |
| tinted | accent at 10% light, 12% dark | accent at 55% | as card | none | Banner |

### Rules

- **Real backdrop blur only on floating chrome**: the tab bar, the drawer and the toasts. It blurs the content recorded by `glassSource`, which wraps the scrolling screens. Floating glass sits outside the recording, so it never blurs itself. Glass inside content (cards, buttons, fields) never blurs.
- **Sheets and dialogs** use Android 12+ cross-window blur-behind (`FLAG_BLUR_BEHIND`, 28dp) when the device allows it. Their overlay is `glassChrome` at 86% alpha, so the app stays visible but frosted.
- **Below Android 12** (`GlassBlurSupported` false), chrome and overlays fall back to the denser `glassChromeSolid`. No blur is drawn.
- **The shadow is drawn only outside the shape** (a clip with `ClipOp.Difference`), so it never greys out translucent glass. It drops 35% of its elevation downward.
- **Rim light.** A 1.5dp top highlight fades out by 45% of the height. A 1dp hairline border sits on the whole shape.
- **Ambient background.** The base colour, with two radial glows: marigold top left and blue bottom right, each radius 55% of the longer side. They drift on a 36 s cycle, ticking at 10 fps. They pause when the app is in the background and stand still under reduced motion.

## Shape and depth

Radius follows hierarchy. The Material shape tokens are set in `Theme.kt`, and named components use these values:

| Element | Radius |
|---|---|
| Badge (extraSmall) | 6dp; the count badge is a circle |
| Small: list items, drawer rows, segments | 10dp |
| Buttons and text fields | 12dp |
| Cards, banners, toasts, glass tracks (medium) | 16dp |
| Upcoming-slot panel (large) | 20dp |
| Sheet top corners, dialog | 28dp |
| Drawer trailing corners | 28dp |
| Pills, chips, tab bar, round header buttons | fully round |

## Type

Poppins, with tabular figures (`TextStyle.tabular()`) wherever digits line up in a column.

| Style | Weight | Size / line | Use |
|---|---|---|---|
| displayLarge | Bold | 40 / 48 | Slot numeral on the board |
| displaySmall | Bold | 30 / 38 | Countdown, GPA result |
| headlineMedium | SemiBold | 24 / 32 | Screen titles (centred in the header) |
| headlineSmall | SemiBold | 20 / 28 | Sheet and dialog titles |
| titleLarge | SemiBold | 18 / 26 | Section headings |
| titleMedium | SemiBold | 16 / 24 | Row headline, card title |
| titleSmall | SemiBold | 14 / 20 | Minor headings |
| bodyLarge | Regular | 16 / 24 | Body, drawer items |
| bodyMedium | Regular | 14 / 21 | Supporting text, banners, toasts |
| bodySmall | Regular | 12 / 18 | Fine print, subtitles |
| labelLarge | SemiBold | 14 / 20 | Buttons, chips |
| labelMedium | Medium | 12 / 16, tracking 0.3 | Pills, times |
| labelSmall | Medium | 11 / 14, tracking 0.5 | Selected tab label |
| Overline | SemiBold | 11 / 14, tracking 0.8 | Drawer group labels, uppercase |

Sentence case everywhere, except Overline. It is used only for the drawer's group labels. No single highlighted word in a heading.

## Components

- **Header (`ScreenHeader`, `DetailTopBar`).** Title centred (headlineMedium), with an optional "Updated 5 min ago" subtitle below it in bodySmall. A round glass menu button sits at the left (`LocalOpenMenu`, "Open menu"), and back is at the left on drill-down screens. Round buttons are 44dp glass circles inside a 48dp touch target, with the icon in marigold.
- **Floating tab bar.** A centred glass pill, 64dp tall, at most 340dp wide, 20dp from each side and 12dp above the navigation bar. Four tabs: Attendance, Schedule, Home, Courses. A lighter pill slides with the pager (black 7% in light, white 13% in dark). The selected icon turns marigold ink (`signalText`) and shows its label in labelSmall. Unselected icons are `inkMuted` and carry labels as content descriptions.
- **Drawer.** Width is the smaller of 80% of the screen or 300dp, with 28dp trailing corners, on glass chrome with blur. The profile header has a 48dp marigold circle with the initial in black, the nickname in titleMedium, and "GIU Portal" in `signalText`. Items are Home, Schedule, Attendance, Courses, then Results (Grades, Transcript) and Exams & admin (Exams, Financials, Evaluate, Notifications), then Mail and Settings. The current tab gets a primary tint at 14%, a 3dp bar at its left edge and a 6dp dot; its icon turns `signalText`. Rows are at least 48dp tall.
- **PillChip.** An outlined glass pill, at least 40dp tall. Selected is a solid marigold pill with black text. Use role Checkbox for filters and RadioButton (the default) for single choices.
- **SegmentedPills.** A glass track with 4dp inset. Each segment is at least 44dp tall with a 10dp radius. The selected segment is marigold with black text; the others are `inkMuted`. Two to four short options.
- **Buttons.** All at least 50dp tall, 12dp radius, labelLarge, padding 20 / 12.
  - Primary: marigold fill, black text ("Sign in", "Save").
  - Secondary: glass fill with a 1dp border, ink text ("Cancel").
  - Tonal: the chosen colour at 14% alpha, with full-colour text ("Close request" in danger).
  - Disabled at 45% alpha. Loading swaps the icon for a spinner.
- **GlassSheet.** A bottom sheet with 28dp top corners and a 40 × 4dp grab handle. With a title, it shows a centred headlineSmall title in `signalText` and a round close button at the right. It is frosted behind (cross-window blur) and drags, taps outside or closes to dismiss.
- **GlassDialog.** Same slots as `AlertDialog`: glass with 28dp corners, max 420dp wide, 24dp padding. The title is centred (headlineSmall), the body is bodyMedium in `inkMuted`, and buttons sit right-aligned with an 8dp gap.
- **StatusPill.** A fully round label, at least 24dp tall, labelMedium. Tones: Neutral, Info, Signal, Danger, Success, Warning. Signal is solid marigold with a black label. The other tones are the tone colour at 16% with full-colour text. Each pill carries its text: "Now, ends in 40 min", "Soon", "Passed".
- **Tone colours.** Neutral `inkMuted`, Info `info`, Signal `signalText`, Danger `danger`, Success `success`, Warning `warning`.
- **Banner.** Inline notice for lasting problems. Tinted glass in the tone colour (fill 10% light / 12% dark, border 55%), 16dp radius, at least 40dp tall. The icon and any text action take the tone colour, and the message stays `onSurface`.
- **Toast (`FeedbackHost`).** Glass chrome with blur, 16dp radius, at most 560dp wide, with a 60% accent border. The tone's icon (error, warning or check) and text in `onSurface`, with the action in `signalText`. At least 48dp tall.
- **Upcoming-slot panel (`BoardPanel`).** A large (20dp) glass panel with the `board` fill and a 35% `boardAccent` border. Content is `onBoard`; the slot number and time use `boardAccent`.
- **Session kinds (`SessionKindTag`).** Lecture, Tutorial, Lab and Other: each a solid fill from its token, with its paired on-colour and its text label.

## Layout

- 16dp side gutter; spacing scale 4 / 8 / 12 / 16 / 24 / 32.
- Content is left-aligned. Centre alignment is for headers, empty states and the lock and login screens.
- **Tabs scroll under the floating bar.** Each tab's scrolling container adds `LocalFloatingBarPadding` to its bottom padding. That value is 64dp bar + 2 × 12dp gap + the navigation bar inset. Off the tabs it is 0.
- **Grouped lists over card piles.** Related rows sit in one rounded glass `ListGroup` with hairline dividers under a `SectionHeader`. A separate card per item is for things that are standalone (an exam, a course item).
- Every row is at least 56dp tall; every touch target at least 48dp.
- Pull-to-refresh on every synced screen (`RefreshableContent`). The indicator holds for about a second, a thin line under the top edge shows while the sync runs, and on completion an "Updated" pill drops in (220 ms) and fades out (200 ms). The "Updated 5 min ago" line sits under the title.
- Mail and secondary screens live in the drawer menu, not in the tabs.

```
Home
┌──────────────────────────────┐
│ Good morning, Sara           │  headlineMedium greeting (nickname from Settings)
│ Saturday, 18 October, upd…   │  bodySmall muted
│ [ Courses ]   [ Mail ]       │  quick links: tonal buttons, 56dp
│ ┌──────────────────────────┐ │
│ │ Now · ends in 40 min     │ │  signal pill
│ │ 3   Networks Lab         │ │  displaySmall numeral + titleLarge
│ │     C3.101 · 11:45–13:15 │ │  onBoardMuted
│ └──────────────────────────┘ │  board panel (glass, marigold border)
│ Today                        │  SectionHeader
│ ┌──────────────────────────┐ │
│ │ 1  Math III  8:15–9:45   │ │  ListGroup rows
│ │ 2  …                     │ │
│ └──────────────────────────┘ │
│ Upcoming exams               │
└──────────────────────────────┘
```

## Motion

- **Press.** Glass and buttons shrink to 0.97 while pressed, on a critically damped spring (damping 1.0, stiffness 900). No press scale under reduced motion.
- **Tab indicator** follows the pager's live position in the layout phase, so a swipe moves it without recomposing the bar. The selected tab updates when the swipe settles.
- **Transitions** are unchanged. Tab-to-tab fades and slides over the pager. Screen pushes slide 300 ms with the emphasized curve (0.2, 0, 0, 1). Pops and back move the opposite way. The floating bar fades and slides in over 300 ms and out over 280 ms.
- **Reduced motion** (`Settings.Global.ANIMATOR_DURATION_SCALE == 0`, `rememberReducedMotion()`): no movement, only brief fades. Skeletons are static. The glows stand still. Tab changes are instant.
- Motion only responds to the user (press, expand, open, confirm), plus the slot-strip progress and loading placeholders.

## Interaction

- Discoverable actions: no feature hides behind long-press only. Long-press may be a shortcut, but a visible icon or menu does the same thing.
- Empty states say what will appear and offer the action that fills them ("Refresh now").
- Errors say what happened and how to fix it, with a button where one exists ("Sign in again").
- An action keeps its name through the flow: "Refresh" → "Updated just now"; "Download" → "Downloaded".
- Confirmations only for destructive or irreversible actions.

## Feedback and loading

- **Result of an action → toast** (`FeedbackHost`, `rememberFeedback().show(...)`). One at a time, at the top under the status bar. Glass chrome with blur, tone icon and an accent border. It drops in 24dp over 220 ms, stays 4 s (7 s with an action such as "Undo"), then fades out over 180 ms. Tap to dismiss. Polite live region. A Danger toast also gives a reject haptic. Inline `Banner`s stay the place for lasting problems ("GIU rejected your saved password").
- **First load → skeleton, not spinner.** `LoadingRows` (grouped lists) and `SkeletonCards` (card screens) pulse between 100% and 45% opacity over 900 ms. Static under reduced motion; read once as "Loading". A section shows its skeleton while the first sync runs with nothing cached, and its empty state (with "Refresh now") only after that.
- **Haptics** (`rememberHaptics()`, through the view so the system touch-feedback setting applies): tick on tab change and on chip or segment selection, confirm or reject when a pulled refresh ends, confirm on save, reject when a Danger toast or banner appears.
- **Explain once.** The Schedule tab shows a one-time guide sheet the first time the timetable appears (its header help button reopens it). After an update that adds features, a What's New sheet appears once (`WhatsNew.VERSION`); Settings, About reopens it.

## Schedule editing

Tap a class for its details, then **Edit**; tap an empty cell to **add a class**. The editor sets a name, room, type, a short note ("Quiz 2", shown as "Note" in the cell and in reminders), every other week (starting this or next week), or hides a portal class. Edits stay on the phone and apply everywhere the timetable shows (grid, board, Home, widget, reminders); "Reset to portal" / "Delete class" undoes them, with Undo in the toast. Slot timings can be set by hand in Settings (Ramadan), and reset to the portal's. Share draws the week as a PNG in the light palette (course, room and times only).

## Accessibility floor

- WCAG AA contrast for all text, checked against the worst case: glass over the brightest glow (see the contrast table), not against a flat background. Known gaps are listed under Colour.
- Colour is never the only cue. Every status pill, banner, session kind and "now" marker carries a text label. Tabs carry labels as content descriptions when unselected.
- `contentDescription` on every icon-only button (header menu, back, close, tab icons).
- Layouts survive 200% font scale: no fixed heights on text containers.
- TalkBack-friendly merged rows (`Modifier.semantics(mergeDescendants = true)`). Headings use `heading()`. Toasts are polite live regions.
- Visible focus on keyboard and D-pad.
- Reduced motion is honoured everywhere (see Motion).

## Widget

The home-screen widget (`NextSlotWidget`) is an opaque Glance card, because Glance cannot blur or read `GiuTheme`. Its `BoardColors` values mirror this table; update both together.

| Token | Light (day) | Dark (night) | Use |
|---|---|---|---|
| board | `#18181B` | `#121212` | Card fill (20dp corners, 14dp padding) |
| onBoard | `#FFFFFF` | `#FFFFFF` | Class title |
| onBoardMuted | `#A1A1AA` | `#A1A1AA` | Time range, place |
| signal | accent | accent | "Now, until …" / "Next, …" label |
| numeral | accent | accent | Slot number (44sp bold) |

Only the launcher's day and night modes differ, and only in the card fill. The accent is the colour theme's dark accent made to reach 4.5:1 on both card fills (`Themes.widgetAccent`): `#F6B520` for Marigold. The widget reads the theme from the settings store when it redraws; changing the theme in Settings redraws it.
