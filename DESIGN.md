---
version: alpha
name: Droidspaces
description: The visual language of the Droidspaces Android app. Calm Material 3 Expressive in the manner of Android's own Settings app. Segmented rows on a tonal screen, real Material buttons, no outlines, colour always from the theme.
colors:
  primary: "#2D6A45"
  on-primary: "#FFFFFF"
  primary-container: "#B0F1C2"
  on-primary-container: "#00210F"
  secondary-container: "#D1E8D4"
  on-secondary-container: "#0D1F13"
  tertiary-container: "#BEEAF7"
  on-tertiary-container: "#001F26"
  warning-container: "#FFDF9E"
  on-warning-container: "#261A00"
  error: "#B3261E"
  on-error: "#FFFFFF"
  error-container: "#F9DEDC"
  on-error-container: "#410E0B"
  background: "#EAEFE8"
  surface-container: "#FFFFFF"
  surface-container-high: "#E5EAE2"
  surface-container-highest: "#DFE4DD"
  on-surface: "#181D19"
  on-surface-variant: "#414942"
  outline: "#717971"
  dark-primary: "#95D5A8"
  dark-on-primary: "#00391D"
  dark-primary-container: "#0F512F"
  dark-on-primary-container: "#B0F1C2"
  dark-secondary-container: "#384B3D"
  dark-on-secondary-container: "#D1E8D4"
  dark-tertiary-container: "#214C57"
  dark-on-tertiary-container: "#BEEAF7"
  dark-warning-container: "#5D4200"
  dark-on-warning-container: "#FFDF9E"
  dark-error: "#F2B8B5"
  dark-on-error: "#601410"
  dark-error-container: "#8C1D18"
  dark-on-error-container: "#F9DEDC"
  dark-background: "#0F1511"
  dark-surface-container: "#1C211C"
  dark-surface-container-high: "#262B27"
  dark-surface-container-highest: "#313631"
  dark-on-surface: "#DFE4DD"
  dark-on-surface-variant: "#C0C9BF"
  dark-outline: "#8B938A"
  amoled-background: "#000000"
  amoled-surface-container: "#181D19"
  amoled-surface-container-high: "#262B27"
  amoled-surface-container-highest: "#313631"
typography:
  headline-large:
    fontFamily: Google Sans Flex
    fontSize: 32px
    fontWeight: 500
    lineHeight: 40px
    letterSpacing: 0px
  headline-medium:
    fontFamily: Google Sans Flex
    fontSize: 28px
    fontWeight: 500
    lineHeight: 36px
    letterSpacing: 0px
  title-large:
    fontFamily: Google Sans Flex
    fontSize: 22px
    fontWeight: 500
    lineHeight: 28px
    letterSpacing: 0px
  title-medium:
    fontFamily: Google Sans Flex
    fontSize: 16px
    fontWeight: 500
    lineHeight: 24px
    letterSpacing: 0px
  title-small:
    fontFamily: Google Sans Flex
    fontSize: 14px
    fontWeight: 600
    lineHeight: 20px
    letterSpacing: 0px
  body-large:
    fontFamily: Google Sans Flex
    fontSize: 16px
    fontWeight: 400
    lineHeight: 24px
    letterSpacing: 0px
  body-medium:
    fontFamily: Google Sans Flex
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  body-small:
    fontFamily: Google Sans Flex
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
    letterSpacing: 0px
  label-large:
    fontFamily: Google Sans Flex
    fontSize: 14px
    fontWeight: 500
    lineHeight: 20px
    letterSpacing: 0px
  label-medium:
    fontFamily: Google Sans Flex
    fontSize: 12px
    fontWeight: 500
    lineHeight: 16px
    letterSpacing: 0px
  mono-medium:
    fontFamily: JetBrains Mono
    fontSize: 14px
    fontWeight: 400
    lineHeight: 20px
    letterSpacing: 0px
  mono-small:
    fontFamily: JetBrains Mono
    fontSize: 12px
    fontWeight: 400
    lineHeight: 16px
    letterSpacing: 0px
rounded:
  extra-small: 4px
  small: 8px
  medium: 12px
  large: 16px
  large-increased: 20px
  extra-large: 28px
  full: 9999px
spacing:
  gap: 2px
  xs: 4px
  sm: 8px
  md: 12px
  lg: 16px
  xl: 20px
  xxl: 24px
  xxxl: 32px
  gutter: 16px
  gutter-setup: 24px
  gutter-compact: 8px
  touch: 48px
  row: 56px
  row-two-line: 72px
  leading: 40px
  text-start: 72px
motion:
  fast:
    duration: 150ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  medium:
    duration: 200ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  slow:
    duration: 300ms
    timingFunction: cubic-bezier(0.2, 0, 0, 1)
  blink:
    duration: 1400ms
    timingFunction: cubic-bezier(0.4, 0, 0.2, 1)
components:
  screen:
    backgroundColor: "{colors.background}"
    textColor: "{colors.on-surface}"
    typography: "{typography.title-large}"
  row:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface}"
    typography: "{typography.title-medium}"
    rounded: "{rounded.extra-small}"
    height: 72px
    padding: 12px 16px
  row-supporting:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface-variant}"
    typography: "{typography.body-medium}"
  group:
    rounded: "{rounded.large-increased}"
  section-label:
    backgroundColor: "{colors.background}"
    textColor: "{colors.primary}"
    typography: "{typography.title-small}"
  row-icon:
    backgroundColor: "{colors.secondary-container}"
    textColor: "{colors.on-secondary-container}"
    rounded: "{rounded.full}"
    size: 40px
  distro-icon-running:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    rounded: "{rounded.medium}"
    size: 40px
  distro-icon-stopped:
    backgroundColor: "{colors.surface-container-highest}"
    textColor: "{colors.on-surface-variant}"
    rounded: "{rounded.full}"
    size: 40px
  distro-icon-changing:
    backgroundColor: "{colors.secondary-container}"
    textColor: "{colors.on-secondary-container}"
    rounded: "{rounded.full}"
    size: 40px
  distro-icon-failed:
    backgroundColor: "{colors.error-container}"
    textColor: "{colors.on-error-container}"
    rounded: "{rounded.full}"
    size: 40px
  log-button-live:
    backgroundColor: "{colors.secondary-container}"
    textColor: "{colors.on-secondary-container}"
    rounded: "{rounded.full}"
    size: 40px
  log-button-failed:
    backgroundColor: "{colors.error-container}"
    textColor: "{colors.on-error-container}"
    rounded: "{rounded.full}"
    size: 40px
  state-card-ready:
    backgroundColor: "{colors.primary-container}"
    textColor: "{colors.on-primary-container}"
    typography: "{typography.title-large}"
    rounded: "{rounded.extra-large}"
    padding: 20px
  state-card-update:
    backgroundColor: "{colors.tertiary-container}"
    textColor: "{colors.on-tertiary-container}"
    typography: "{typography.title-large}"
    rounded: "{rounded.extra-large}"
    padding: 20px
  state-card-warning:
    backgroundColor: "{colors.warning-container}"
    textColor: "{colors.on-warning-container}"
    typography: "{typography.title-large}"
    rounded: "{rounded.extra-large}"
    padding: 20px
  state-card-error:
    backgroundColor: "{colors.error-container}"
    textColor: "{colors.on-error-container}"
    typography: "{typography.title-large}"
    rounded: "{rounded.extra-large}"
    padding: 20px
  state-card-neutral:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface}"
    typography: "{typography.title-large}"
    rounded: "{rounded.extra-large}"
    padding: 20px
  button-filled:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: 44px
  button-tonal:
    backgroundColor: "{colors.secondary-container}"
    textColor: "{colors.on-secondary-container}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: 44px
  button-neutral:
    backgroundColor: "{colors.surface-container-highest}"
    textColor: "{colors.on-surface}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: 44px
  button-failed:
    backgroundColor: "{colors.error-container}"
    textColor: "{colors.on-error-container}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: 56px
  bottom-action:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: 56px
  add-button:
    backgroundColor: "{colors.primary-container}"
    textColor: "{colors.on-primary-container}"
    rounded: "{rounded.large}"
    size: 56px
  menu:
    backgroundColor: "{colors.surface-container-highest}"
    textColor: "{colors.on-surface}"
    typography: "{typography.body-large}"
    rounded: "{rounded.large}"
  navigation-bar:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface-variant}"
    typography: "{typography.label-medium}"
    height: 80px
  navigation-indicator:
    backgroundColor: "{colors.secondary-container}"
    textColor: "{colors.on-secondary-container}"
    rounded: "{rounded.full}"
  search-bar:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface-variant}"
    typography: "{typography.body-large}"
    rounded: "{rounded.full}"
    height: 56px
  filter-chip:
    backgroundColor: "{colors.background}"
    textColor: "{colors.on-surface-variant}"
    typography: "{typography.label-large}"
    rounded: "{rounded.small}"
    height: 32px
  filter-chip-selected:
    backgroundColor: "{colors.secondary-container}"
    textColor: "{colors.on-secondary-container}"
    typography: "{typography.label-large}"
    rounded: "{rounded.small}"
    height: 32px
  text-field:
    textColor: "{colors.on-surface}"
    typography: "{typography.body-large}"
    rounded: "{rounded.large}"
  dialog:
    backgroundColor: "{colors.surface-container-high}"
    textColor: "{colors.on-surface}"
    typography: "{typography.title-large}"
    rounded: "{rounded.extra-large}"
    padding: 24px
  bottom-sheet:
    backgroundColor: "{colors.surface-container-high}"
    textColor: "{colors.on-surface}"
    typography: "{typography.title-large}"
    rounded: "{rounded.extra-large}"
  notice-info:
    backgroundColor: "{colors.tertiary-container}"
    textColor: "{colors.on-tertiary-container}"
    typography: "{typography.body-medium}"
    rounded: "{rounded.large-increased}"
    padding: 16px
  notice-good:
    backgroundColor: "{colors.primary-container}"
    textColor: "{colors.on-primary-container}"
    typography: "{typography.body-medium}"
    rounded: "{rounded.large-increased}"
    padding: 16px
  notice-warning:
    backgroundColor: "{colors.warning-container}"
    textColor: "{colors.on-warning-container}"
    typography: "{typography.body-medium}"
    rounded: "{rounded.large-increased}"
    padding: 16px
  notice-error:
    backgroundColor: "{colors.error-container}"
    textColor: "{colors.on-error-container}"
    typography: "{typography.body-medium}"
    rounded: "{rounded.large-increased}"
    padding: 16px
  machine-output:
    backgroundColor: "{colors.surface-container}"
    textColor: "{colors.on-surface}"
    typography: "{typography.mono-small}"
    rounded: "{rounded.large-increased}"
    padding: 16px
  code-block:
    backgroundColor: "{colors.surface-container-highest}"
    textColor: "{colors.on-surface}"
    typography: "{typography.mono-small}"
    rounded: "{rounded.large}"
    padding: 16px
  button-text:
    backgroundColor: "{colors.surface-container-high}"
    textColor: "{colors.primary}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: 44px
  button-text-destructive:
    backgroundColor: "{colors.surface-container-high}"
    textColor: "{colors.error}"
    typography: "{typography.label-large}"
    rounded: "{rounded.full}"
    height: 44px
  terminal:
    backgroundColor: "{colors.background}"
    textColor: "{colors.on-surface}"
    typography: "{typography.mono-small}"
---

# DESIGN.md

The visual language of the Droidspaces Android app. Screen, component and theme code under
`Android/app/src/main/java/com/droidspaces/app/ui/` follows it. The C backend has no UI, so none
of this applies to `src/`.

The front matter holds the values as tokens in the
[design.md](https://github.com/google-labs-code/design.md) format; the prose says when each one
applies. dp and sp are written as px there, because the format knows no other units.
`npx @google/design.md lint DESIGN.md` must report 0 errors.

## Overview

### What the app looks like, and why

**It should feel like Google's own engineers made it.** The model is Android's Settings app:
Material 3 Expressive used calmly. Professional, never playful.

**Rows, not cards.** A screen is a stack of groups. A group is a stack of rows with a 2dp gap
between them, on a tonal background. Nothing has an outline.

**Real Material components.** A button is a `Button`, a menu is a menu, the bottom bar is a
`NavigationBar`, all at their own defaults unless this file says otherwise.

**Colour points at the next useful thing.** Start is loud, Stop is quiet, red means something
is broken, blocked or about to be deleted.

**State is an icon and a word.** Never a dot, a pill or a coloured edge.

### How to use this file

Components first, values second. The Reuse Inventory in [CONTRIBUTING.md](./CONTRIBUTING.md)
lists what exists. If one fits, use it and stop reading here. Build from the values only when nothing shared covers the case.

### What is approved and what is not

Ravindu reviewed every screen, state, dialog and sheet of the app as a drawing, 282 of them, and
how they move. What this file says is settled, whether it is his own choice or the detail that
makes the drawings come out the same twice. Rules he turned down are under "Decided exceptions", so
nobody proposes them again.

One thing is open, and marked **Not settled** where it comes up: the terminal's keys on a 240x320
screen.

## Colors

Roles come from `MaterialTheme.colorScheme`, and `ui/theme/Theme.kt` and `ui/theme/Color.kt` name
its colours. Two files name others, which no role covers: `AnsiColorParser` the 16 terminal colours,
and `ColorPaletteSwatch` the black and white of its tick, which lies on a palette's colours and not
on the app's. Dynamic colour is on by default, the `ThemePalette` fallbacks serve older devices and
users who turn it off, and AMOLED is a switch on top of either. All of them stay, and a hardcoded
colour breaks all of them at once.

The colour tokens are **Broccoli**, the default fallback palette: light, then `dark-`, then
`amoled-` for the four surfaces AMOLED changes. A wallpaper replaces every value and keeps every
role, so code names the role.

**Every fallback palette is a full scheme,** light and dark, in `Color.kt`, made with Material's
tonal palettes and never by blending two colours. AMOLED comes from the dark one. Each keeps a
character of its own:

| Palette | Primary | Secondary | Tertiary |
| --- | --- | --- | --- |
| Broccoli | Green | Grey green | Blue |
| Sand | Gold | Sand | Olive |
| One UI | Blue | Grey blue | Violet |
| Fedora | GNOME blue | Soft blue | Violet |
| Catppuccin | Its Macchiato blue | Lavender | Mauve |
| Ocean | Deep blue | Cyan | Teal |
| Forest | Leaf green | Olive | Blue |
| Sunset | Orange | Amber | Violet |
| Amethyst | Purple | Violet | Blue |
| Sakura | Pink | Rose | Violet |

A new or changed palette is measured before it goes in, in all three modes: 4.5:1 for every text on
every step it can stand on and for every `on` role on its container, 3:1 for outlines and bars. Its
tertiary stays clear of amber and red, which mean something.

### Surfaces

Four steps, the same names in every mode:

| Step | Role | Used for |
| --- | --- | --- |
| Screen | `background` | Behind everything: top bar, terminal and console included |
| Row | `surfaceContainer` | Rows, blocks, logs, the navigation bar, the search bar |
| Shell | `surfaceContainerHigh` | Dialogs and bottom sheets, with rows and logs inside them on the row step |
| Raised | `surfaceContainerHighest` | Menus, neutral buttons, a stopped container's icon, a code block inside a row |

The names only hold in every mode because the theme arranges them, once, for dynamic and
fallback schemes alike:

```kotlin
// Light: white rows on a tinted screen, as in Android's Settings. Material has it the other way.
private fun ColorScheme.withLightRows() = copy(
    background = surfaceContainer,
    surface = surfaceContainer,
    surfaceContainer = surfaceContainerLowest,
)

// AMOLED: a black screen with rows one step darker. Dialogs, sheets and menus keep the dark theme's
// colours: one step darker too, they would hide the rows on them.
private fun ColorScheme.amoled() = copy(
    background = AMOLED_BLACK,
    surface = AMOLED_BLACK,
    surfaceContainerLowest = AMOLED_BLACK,
    surfaceContainerLow = surfaceContainerLowest,
    surfaceContainer = surfaceContainerLow,
)
```

Dark needs no change. Never branch on `isDark` to pick a surface.

### Text and icons

| Content | Role |
| --- | --- |
| Titles, values, the word on a neutral button | `onSurface` |
| Supporting text, labels of facts, plain icons, placeholders | `onSurfaceVariant` |
| Section labels | `primary` |
| Anything on a coloured container | that container's `on` role |
| Disabled | `onSurface` at `0.38f`, on a fill of `onSurface` at `0.12f` where there is one |
| Read on an earlier visit, and not yet again | the value's own role at the same `0.38f`, its usage bar too |

No other alpha on text. `onSurfaceVariant` is already the quiet one.

### What the colours mean

| Meaning | Container | Content |
| --- | --- | --- |
| Running, ready, a good result | `primary` or `primaryContainer` | `onPrimary`, `onPrimaryContainer` |
| Changing: starting, stopping, restarting | `secondaryContainer` | `onSecondaryContainer` |
| Good to know, or an update that is running | `tertiaryContainer` | `onTertiaryContainer` |
| Works, with a risk or a limit | `warningContainer` | `onWarningContainer` |
| Broken, blocked, failed, dangerous | `errorContainer` | `onErrorContainer` |
| A wrong value, a button that deletes | none | `error` |
| Stopped, checking, nothing to say | a surface step | `onSurfaceVariant` |

Stopped is not an error, so it is never red. Stopping is not destructive, so the Stop button is
not red either.

## Typography

Google Sans Flex for words, JetBrains Mono for what the machine wrote. Two families, no third.
"Use system font" in Settings, off by default, puts the phone's own font in place of Google Sans
Flex: `FontFamily.Default`, which is the font picked on the phone where the phone lets people pick.
It can be wider, and may come in one weight only. JetBrains Mono stays. Only the terminal has a font
picker, for its own text.

The weight lives in `ui/theme/Type.kt`, so a call site names a style and nothing else: no
`fontWeight`, no `fontSize`, no `letterSpacing`, no `.uppercase()`.

| Used for | Style | Size and weight |
| --- | --- | --- |
| A large number, such as the counts on Home | `headlineLarge` | 32/40, 500 |
| Title of a setup page | `headlineMedium` | 28/36, 500 |
| Screen, dialog, sheet and state card title, empty state title, the word on an operation page | `titleLarge` | 22/28, 500 |
| Row title, value under a fact's label | `titleMedium` | 16/24, 500 |
| Section label | `titleSmall`, `primary` | 14/20, 600 |
| Text typed into a field, menu item, setup copy | `bodyLarge` | 16/24, 400 |
| Supporting text, facts, dialog copy | `bodyMedium` | 14/20, 400 |
| Helper and error text under a field | `bodySmall` | 12/16, 400 |
| Button and chip label | `labelLarge` | 14/20, 500 |
| Navigation label | `labelMedium` | 12/16, 500 |
| Machine value, service name | `MonoMedium` | 14/20, 400 |
| Machine value as a row's supporting text, logs, code | `MonoSmall` | 12/16, 400 |

The other slots keep Material's sizes in the same family, for library components that read them.
Tracking is 0 everywhere; Material's positive tracking is tuned for Roboto.

Machine text is an IP address, a hostname, a kernel version, an architecture, a user, a unit or
interface name, a path, a flag, a log line, a config file. A size, a percentage or an uptime is
words, even with digits in it.

Google Sans Flex has no Cyrillic, Greek, Arabic or CJK, and the app ships 30 languages. Compose
falls back to the system font for those, so never measure a layout by the Latin width. Bundle
static 400, 500 and 600 cuts under its OFL licence: the full variable file is 3.9 MB.

## Layout

### Spacing

The scale is **4, 8, 12, 16, 20, 24, 32**, plus **2** between rows of a group. Nothing else.

| Gap | Value |
| --- | --- |
| Screen edge | 16, via `screenGutter()`; 24 in the setup flow |
| Between groups, and under the last one | 12, carried by the group itself |
| Between rows of a group | 2 |
| Section label | 8 above, 8 below, on top of the group's 12 |
| Inside a row or block | 16 horizontal, 12 vertical |
| Around the content of a solid block or a state card | 16, 20 |
| Leading icon to text | 16 |
| Between lines of facts in one block | 8 |
| Between buttons, icon to its label, chip to chip | 8 |
| Dialog and sheet inner padding | 24 |

The group carries its own bottom gap, so a screen never puts a `Spacer` between groups. The first
thing under the top bar starts 8 below it.

### One set of lines on every screen

A user switching tabs should see nothing jump sideways. Measured from a row's edge:

- **16** is where everything starts: icons, section labels, and text in a row without an icon.
- **72** is where text starts in a row with a leading icon, because the leading slot is always 40
  wide. A plain 24dp icon, a radio or a checkbox is centred in that slot.
- **16 from the end** is where the last 24dp glyph stops. A trailing `IconButton` has 8dp of its
  own around the glyph, so that row pads its end by 4 (`iconButtonInset()`).
- The top bar title starts at 16 on a tab.

A row is at least **56** tall with one line and **72** with two. Those are minimums: text wraps and
the row grows, at large font sizes and in long languages. Leading and trailing parts stay
vertically centred when it does.

### Dividers

A divider is the 2dp gap between two rows, showing the screen through. There is no
`HorizontalDivider` in this app, apart from the line under the terminal's bars. The gap goes **only
where the next thing starts**:

- Between rows that are separate items: settings, device facts on Home, services.
- Between a container and what you can do with it.
- **Never through facts about one thing.** Usage and Details are one solid block each.

| Screen | Gaps |
| --- | --- |
| Containers card | One, between the info and the buttons |
| Panel card | Header, IP address, usage, Anland desktop, Terminal: a gap between each |
| Container info | Header, Anland desktop, Console, Terminal. Usage solid. Details solid. Login user, services |
| Repository card | One, between the info and the button |

The Panel's IP address has a row of its own, with a gap above and below. That is a decision and
not an exception to spread.

Too many gaps make a table and none at all make a slab. Both were tried and rejected.

### Small screens

Droidspaces runs on 240x320 flip phones and on phones in landscape with the keyboard up, so every
screen is checked at both.

- Below 320dp wide (`isCompactWidth()`): the gutter is 8, and a row pads 12 instead of 16. CPU
  stands over Memory, and two fields side by side stack. Restart and Stop stay side by side and drop
  their icons. The log button moves down to the end of the facts line, never into the menu, because
  a hidden button cannot blink. The two text buttons of a dialog stay side by side.
- Below 480dp tall (`isShortHeight()`): the top bar is 48, the bottom bar is a `ShortNavigationBar`
  (64 instead of 80), and a bottom action keeps its height
  and has 8 over and under it, with its sides on the screen's gutter. A dialog keeps its
  title and its buttons, and everything between them scrolls as one.
- A failed operation keeps its red box to one short line there, so some log stays in view.
- No fixed widths or heights on anything that holds text: `heightIn(min = ...)`. Every text in a
  row takes `weight(1f)`.
- Test with `adb shell wm size 240x320` and `wm density 120`, then 160. Read the current
  `wm density` first and put it back after.

**Not settled:** the terminal at 240x320, where seven keys in a row leave 30dp for each.

### Touch and TalkBack

- Anything tappable is at least **48dp**. No design argument overrides that, and the terminal's keys
  and tabs are the one decided exception. The 44dp buttons and 40dp icon buttons sit in 48dp touch
  areas, which Material gives them; never switch that off.
- A row is one target and one announcement: title, supporting text, state. A switch or radio inside
  it takes `onCheckedChange = null` or `onClick = null`, and the row is `toggleable` or
  `selectable`.
- The state word is always text on screen, so the icon that repeats it has a null
  `contentDescription`. The same goes for leading icons and chevrons.
- Every `IconButton` has a description that names its container or service: "More options for
  Ubuntu 24.04", not "More options".
- Directional icons come from `Icons.AutoMirrored`, and padding is start and end, never left and
  right. The app ships Arabic and Persian.

## Elevation & Depth

Flat. Depth is a step in the surface colour. Two things cast a shadow, at Material's defaults,
because they float over content that scrolls: the add button with its menu, and dropdown menus.
A row being dragged in a list you can reorder is the third, for as long as the finger is down.

Nothing has an outline, with two exceptions: a text field, whose outline is what says it is one,
and a filter chip that is not picked, which is Material's own.

## Shapes

Use `MaterialTheme.shapes`. Every radius here is one of its defaults, so nothing needs
`RoundedCornerShape(n.dp)`.

| Radius | Shape | Used for |
| --- | --- | --- |
| 28 | `extraLarge` | State card, dialog, top corners of a sheet |
| 20 | `largeIncreased` | Outer corners of a group, colored box, log |
| 16 | `large` | Add button, menu, text field, code block |
| 12 | `medium` | A running container's icon |
| 8 | `small` | Filter chip |
| 4 | `extraSmall` | Inner corners: every row and block inside a group |
| Full | `CircleShape` | Buttons, search bar, icon circles, navigation indicator |

The group clips its column to 20 and each row has 4, so the outer corners come out right for any
number of rows, one included, and for rows that come and go. No row needs to know its position.

## Motion

Premium, not playful. **Motion explains, it never entertains:** something moves only because it
opened, closed, changed or finished.

- **No bounce,** no wobble, no button that changes shape when pressed. Two exceptions, both chosen:
  Google's loading indicator, which changes shape as it turns, and the wavy bar on a download from
  the repository.
- **Small things are fast, screens take a little longer,** and all of it is over in about a third of
  a second.
- **Something answers every tap at once:** the ripple, then the changed word and the ring, even when
  the root command behind it takes a second.
- **Lists stay still.** Rows do not fly in when a screen opens. `AnimatedListEntry` is for a card
  that is added or removed while the user looks at the list.
- **With animations off** in Android, everything switches at once and nothing is lost.

### Timing

`DroidspacesTheme` sets `MotionScheme.standard()`, whose springs do not visibly overshoot. Every
animation takes its spec from `MaterialTheme.motionScheme`: a **spatial** spec for what moves or
changes size, an **effects** spec for colour and fades. Never type a spring or a duration.

| Speed | Spec | For |
| --- | --- | --- |
| Fast | `fastSpatialSpec()`, `fastEffectsSpec()` | Navigation indicator, chips, menus |
| Default | `defaultSpatialSpec()`, `defaultEffectsSpec()` | Tabs, sheets, buttons, the distro icon, usage bars, what expands or collapses |
| Slow | `slowSpatialSpec()`, `slowEffectsSpec()` | Whole screens, the dim behind a sheet |

The `motion` tokens are the nearest fixed timings (150, 200, 300 ms), for tools that have no
springs. The one timing the scheme lacks is the log button's blink, `AnimationUtils.blinkSpec()`.

### What moves, and how

| Moment | Motion |
| --- | --- |
| Changing tab | Fade through: the old tab is gone in about 70 ms, then the new one fades in, growing from 97%. Never a slide past the tabs between |
| Opening a screen, a wizard step too | It slides in from the end. The one underneath drifts back by a quarter of its width and dims by 40% |
| Going back | The same, reversed |
| Bottom sheet | Rises from the bottom while the screen dims, and sinks the same way |
| Start, stop, restart | See Containers |
| The backend updates | See State card |
| A long operation ends | The bar fades and keeps its place, the word changes, Done fades in at the bottom. Nothing else moves |
| Welcome pages | The page follows the swipe, and the shape behind the icon stays in place and morphs from page to page |
| Usage bars | Ease to each new reading. The numbers beside them just change |
| A value arrives | It fades in where it was waited for. An address that needs a second line opens the row to it instead of jumping there |
| A value from an earlier visit is read again | It comes back from `0.38f` to full strength where it stands. Nothing around it moves |
| A page has its first answer | The loading indicator fades over into the page, cards and all. The cards do not fly in |
| A row that is only sometimes there, like Anland desktop | It opens and closes like a card of a list |
| The add button | The plus turns into a cross and its items fade in from just below |

- **Tabs** stay in their `HorizontalPager`, so a finger can still swipe between them and the tab
  follows it. A tap fades out, calls `scrollToPage`, and fades in. Keep all three composed
  (`beyondViewportPageCount = 2`), or the tap builds a whole tab in the middle of its fade. Only not in
  the first frame of a slide back to Home: the two out of sight wait until the page stands, and
  while the state card says Updating they wait until it has changed its face, because building them
  takes the frames its spinner needs. A tab
  starts at the top each time: its list goes there once it is out of sight. Coming back from a page
  over the tabs keeps the place.
- **Screens** get their motion once, on the `NavHost`, with `slideIntoContainer` and
  `slideOutOfContainer` towards `Start` and `End`, which turn around by themselves in Arabic and
  Persian. No destination sets its own, except the setup flow: its pages share one frame, so they
  keep fading into each other.
- **What loops:** the signs under "Waiting" and the log button's blink, nothing else.
- **`DsRefreshButton`** reloads a list in place. Google's loading indicator takes the icon's place
  on every tap, for 600 ms at least, because most reloads finish in milliseconds and the tap would
  look ignored. The icon itself does not move.

### Waiting

Four signs, each with one job, so a person learns them once:

| Sign | For |
| --- | --- |
| Google's loading indicator: `LoadingIndicator` with a `LoadingSize` | A short wait. 24 in a row, a button or a box and before a terminal opens, 48 on a page and in a dialog, 144 in the setup hero |
| Ring around the distro icon, and in place of the state card's icon | A container that starts, stops or restarts, a backend that updates |
| Flat bar: `LinearProgressIndicator` with no `progress` | A long operation. The tools report no percentage, so the bar shows none |
| Wavy bar with a percentage: `LinearWavyProgressIndicator` | A repository download, nothing else |

- 24 is Google's minimum for the loading indicator, and `LoadingSize.Small` is no smaller. It
  keeps Google's own timing, and stands still with animations off.
- **Refresh never empties a list.** The list stays, stays usable, and the loading indicator stands
  in the refresh button's place.
  `LoadingContent` is for the first load only.
- **One reading, one indicator.** A page keeps its shape from the first frame: every label stands,
  and the values that are not there yet leave their places free. The indicator stands once for all of
  them, in the line under the container's name, and all of them fade in together. A place has its own
  only when it waits for something else: the address in a container's first minute, the services.
  There is no grey skeleton and no shimmer: Material has none for phones.
- **The word "Checking" is only for TalkBack,** which reads it in place of the indicator, and in the
  state card on Home.
- **Waiting is for the very first time** after an install, when nothing is known. After that the
  last known value stands there at once, and changes only when the new answer differs.
- **What belongs to one run of a container ends with it:** its hostname, address, uptime, CPU, memory
  and count of services. After a start or a restart their places wait, at the same height, until this
  run has been read, never with what the last one had.
- **After a minute or more away from the app** nobody can tell yet which run a value was of. It stays
  where it stands, dimmed at once like something disabled, and nothing closes or moves. The app asks for the
  init's pid at once, which is much faster than a reading. Another pid, or none, ends the value there,
  and its place waits. The same pid leaves it dimmed until the new reading is in. If that fails, the
  page says so instead of leaving it dimmed. TalkBack says "Checking" after a dimmed value.
- **The best wait is none.** Once the list of containers is in, one reading goes ahead while Home is
  up, so the Panel mostly opens with its values there. One, not a poll: a tab nobody looks at reads
  nothing.
- **Whether a container runs is asked at every start of the app.** Until the answer is in, its card
  waits with its buttons faded, and the Panel shows the loading indicator, not "No containers
  running".

### Smooth before pretty

**If a screen drops frames on a real phone, its animation goes before its smoothness does.**

- Animate alpha, translation and scale, inside `graphicsLayer { }` or `offset { }`, so a frame
  redraws without recomposing. Never read an animated value in composition when a lambda will do.
- No blur, and no animated shadow.
- Animate size only on something small, like the buttons of one card or one expanding row.
- Judge it on a release build. A debug build is slow whatever the code does.

## Voice & Content Strategy

- **Sentence case everywhere.** "Edit configuration", "Running". No capitals for style.
- **Short and plain.** Say what happened, then what a tap does: "Some files are missing. Tap to
  repair."
- **The name is written out.** Anland and Terminal always carry their names, never an icon alone.
- **Numbers read as words:** "412 MB of 1 GB", "Running for 5 h 22 min", "cores 0 to 1".
- **Say the whole sentence.** "Stopping docker.service...", then "docker.service stopped". Never
  build one from pieces, which no language can translate.
- **Say what a setting has, not how it is stored:** "3 variables", "No variables", "User 1000 can
  edit".
- **What could not be read says "Unknown".** Never a made-up localhost, 127.0.0.1 or 0.
- Keep an existing string when it says the same thing. The labels in this file show the tone; a
  changed English string sends every translation back to work, so change one only when its case
  or its meaning is wrong here. Every new text goes in `strings.xml`.

## Components

### Groups, rows and blocks

```kotlin
GroupHeader("This device")
SettingsGroup {
    FactRow(icon, "Kernel", version, mono = true)       // something to read
    NavRow(icon, "Language", value, onClick = { })      // leads somewhere
    SwitchItem(icon, "AMOLED mode", summary, checked) { }
    GroupBlock { /* lines of facts about one thing */ } // solid, nothing to tap
}
```

`SettingsGroup` is a column with the 2dp gap, clipped to 20. Every row in it draws its own
`surfaceContainer` with 4dp corners, through one shared `Modifier.groupRow()`, and puts
`clickable` after it so the ripple stays inside the row. Two tiles side by side, like the counts
on Home, are a `Row` built the same way.

A group inside a `LazyColumn` cannot clip its column. There, and only there, a row takes its
corners from its index: `Modifier.groupRow(index, count)`.

| Part of a row | Value |
| --- | --- |
| Leading, a setting or a fact | `RowIcon`: a 24dp icon in a 40dp `secondaryContainer` circle |
| Leading, a container | `DistroIcon`, see below |
| Leading, an action under a container's header | Plain 24dp icon, `onSurfaceVariant`, centred in the 40 slot, so the container's own icon stays the only coloured one |
| Title | `titleMedium`, up to 3 lines, for a large font or a narrow screen |
| Supporting | One text in `bodyMedium`, `onSurfaceVariant`: the current value if there is one, otherwise what the setting does. Mono if a machine wrote it |
| Error | Replaces the supporting text, in `error` |
| Trailing | One of: a chevron, open-in-new, a fold arrow, a switch, up to two icon buttons, a drag handle |

A **chevron** means the row opens something in the app: a page, a dialog, a sheet.
**Open-in-new** means it leaves the app. **Two small arrows** (`UnfoldMore`) mean a menu opens over
the row. A **fold arrow** (`FoldArrow`) means the row opens in place: it points down, and turns over
while the row is open. A row with none of these does nothing when tapped, and has no ripple.

A disabled row dims to `0.38f` as a whole, switch and icon included. A locked switch says why in its
supporting text. A wrong value behind a row shows on the row, in `error`, so nobody has to open a
page to find out.

**Section labels** (`GroupHeader`) name a group when the screen has more than one kind. A group
whose first row already says what it is needs none. There is one level: no headings inside groups,
no labels under labels.

**Facts in a block** are lines of a label at the start and a value at the end, `FactLine`. When
the two do not fit, the value drops under the label.

**A container's addresses** are `AddressLines`, on the Panel and in Details. One address is a
`FactLine` like any other. With more, the line keeps its height and ends in a fold arrow, behind the
container's own address. A tap opens the others under it, one to a line of 48dp, and folds them
again. Holding an address copies it, and a snackbar says which. No copy icons and no count.

**A usage meter** (`UsageMeter`) is a label and value over a 4dp bar: `primary` on
`secondaryContainer`, no stop mark at the end and no gap in the track.

```kotlin
LinearProgressIndicator(
    progress = { fraction },
    modifier = Modifier.fillMaxWidth(),
    // Material adds the round caps to the gap, so this is what makes the track unbroken
    gapSize = (-4).dp,
    drawStopIndicator = {},
)
```

### The distro icon is the status

`DistroIcon` is one shared component. A 24dp glyph in a 40dp shape:

| State | Shape | Colours | Word |
| --- | --- | --- | --- |
| Running | Rounded square, 12 | `primary`, `onPrimary` | Running, or "Running for 7 min" where there is room |
| Stopped | Circle | `surfaceContainerHighest`, `onSurfaceVariant` | Stopped |
| Changing | Circle with a 3dp `primary` ring 4dp outside it | `secondaryContainer`, `onSecondaryContainer` | Starting, Stopping, Restarting, or what else is running |
| Failed to start | Circle | `errorContainer`, `onErrorContainer` | Couldn't start |

The word is always there, as the row's supporting text, because shape and colour alone fail
colour-blind users and TalkBack. On the cards it is a polite live region, so TalkBack reads each
change once. The ring draws outside the 40 and takes no space, so nothing moves when it appears.

**No status dots, anywhere.** Not beside a name, on a tab, or in a list.

### State card

One card for every state of the backend, at the top of Home: `DroidspacesStatusCard`. Radius 28,
padding 20, a filled 36dp icon, 16, then a `titleLarge` title over one `bodyMedium` line. Only the
colour, the icon and the words change. The colour below names a container and its `on` role; "row"
is `surfaceContainer`. A chevron means a tap fixes or opens something, and is there exactly when
the last column has an entry. A ready card takes taps too and shows the ripple, but has no chevron:
they fix nothing.

| State | Colour | Icon | Title | Line | Tap |
| --- | --- | --- | --- | --- | --- |
| Ready | primary | `check_circle` | Backend is ready | Version 7.6.0, daemon mode | |
| Checking | row | `hourglass_empty` | Checking the backend | This only takes a moment | |
| Updating | tertiary | ring | Updating to 8.0.0 | Containers keep running | |
| Updated | primary | `download_done` | Backend updated | Now on version 8.0.0 | |
| Restart recommended | warning | `restart_alt` | Restart recommended | Reboot to finish the update | |
| Update failed | error | `sync_problem` | Update failed | Tap to try again | Installer |
| Damaged | error | `build` | Backend is damaged | Some files are missing. Tap to repair | Installer |
| Not installed | error | `download` | Backend not installed | Tap to install it | Installer |
| No root | error | `tag` | Root access needed | Allow Droidspaces in your root manager | Root check |
| Kernel not supported | error | `error` | Kernel not supported | Tap to see what is missing | Requirements |
| App update | row | `system_update` | App update available | Version 8.0.0 is on GitHub | Release page |

The backend updates itself when the app opens, so nothing asks for that tap. The first thing shown
is Updating.

**An update moves, and the card stays.** While it runs, the place of the icon holds the ring that a
container has, 30dp and 3dp thick in the colour of the text, for at least a second and a half, so a
quick update does not flicker. Then Updated fades in over it, and after four seconds Ready fades in
over that, with the new version. One state is gone before the next can be read, the colour changes
with it, and the card keeps its place and height. Restart recommended and Update failed stay until
somebody deals with them.

- **Damaged** means some of the module, `droidspaces` and `busybox` are there and some are not.
  **Not installed** means none are.
- **App update** can be true along with any other state. It is then a second card right under the
  first, so it never hides what the backend has to say.

### Home

1. The state card.
2. Two count tiles side by side, 2 apart: containers installed and running, a `headlineLarge`
   number over its `bodyMedium` label. Each opens its tab, and both hide without root or a
   supported kernel, when those tabs have nothing to show.
3. **This device**, a group of `FactRow`s: kernel, SELinux, Android version, architecture, ABIs. The
   kernel, the architecture and the ABIs are mono. These are separate items, so they have gaps.
4. **New to Droidspaces?**, one row with open-in-new, in a group of its own.

### Buttons

| Button | Component | For |
| --- | --- | --- |
| Filled | `Button` | The one thing to do next: Start, Install, the button that moves a page on |
| Tonal | `FilledTonalButton` | A good second: Restart, "Add ...", Retry on an empty page |
| Neutral | `FilledTonalButton` in `surfaceContainerHighest`, `onSurface` | Available, not suggested: Stop, Cancel on a download |
| Text | `TextButton` | Every pair of actions at the end of a dialog, a sheet or a page |

Buttons are 44 tall inside a 48 touch area, full radius, with `labelLarge` and a 20dp icon, except
text buttons, which have none. `Modifier.heightIn(min = 44.dp)`, never `height`. Use the overload
without `shapes`, which is the one that does not morph. A label is one line and ellipsizes; if it
wraps, shorten the string. At most one filled button per card, dialog or page.

**Two actions are two text buttons at the end edge, the one that goes on last.** In dialogs, sheets,
log sheets, a failed operation and the kernel options. Never two halves that share the width, and
never a filled button beside a text one. The pair is `DialogFooterRow`: `primary` for both, and
`destructive = true` turns the confirm to `error`.

**One action at the foot of a page is one filled button** over the full width, 56 tall:
`PrimaryActionBottomBar`, on the screen colour, 16 around it, with no line above. "Next: storage",
Save changes, Done, Check requirements.

**Save says how it went in its own place.** `SaveActionBottomBar` is disabled until something
changed and everything is right, then: "Save changes", "Saving..." with the loading indicator,
"Saved" in `primaryContainer`, or "Save failed" in `errorContainer`, which can be tapped again. The
full reason stands in a red box at the top of the form.

**One of a few short words** (a port's protocol) is Material's connected button group: a `Row` with
a 2dp gap of `ToggleButton`s, 48 tall, `secondaryContainer`, the picked one in `primary` and fully
round. Give `ButtonGroupDefaults.connectedLeadingButtonShapes()` and its two siblings a
`pressedShape` equal to their `shape`, so nothing morphs under the finger.

### Colored boxes

What people must not miss stands in a box, not in plain text: `WarningBlock`. The colour is the
meaning, so pick it by the meaning and never by the look. Yellow and red are the same in every
palette. The other two follow it, and are named here as Broccoli has them:

| Colour | Container | Means | Icon |
| --- | --- | --- | --- |
| Blue | `tertiaryContainer` | Good to know, asks for nothing | `info` |
| Green | `primaryContainer` | A good result | `check_circle` |
| Yellow | `warningContainer` | Works, with a risk or a limit | `warning` |
| Red | `errorContainer` | Blocked, failed or dangerous | `error`, or `warning` for danger |

One layout: 16 inside, radius 20, the 24dp icon at the start of the first line, 12, and the title in
`titleMedium` beside it. The text runs under both from edge to edge, 8 below, in `bodyMedium`, so a
long text never sits in a narrow column. A short text without a title stands beside the icon, on
one centre line. Text and icon take the container's `on` role.

The box stands above the group it is about. Where it belongs to one switch, it opens under that
switch, in the same group.

**A wrong value is an error, never a yellow box.** It stands in red under its field or in its row
and holds back Next and Save until it is right. Yellow never blocks: two containers that share an
interface in passthru mode get a yellow box and can be saved, because they can take turns and the
backend refuses the second one while the first runs.

### Containers

A card per container: a `SettingsGroup` of two blocks.

1. **Info.** `DistroIcon`, name, state word, then two icon buttons: view logs and three dots.
   Under them, across the full width, the facts: network mode, disk size, memory limit, process
   limit, CPU limit, cores, in that order, skipping what is not set. Each is an 18dp icon, 4, then the
   bare value in `bodyMedium`, 12 apart, and they wrap as whole items. The icon says what the value
   is of, so the words ("disk", "cores") are left to TalkBack, and no two icons look alike: a globe,
   the disk, a memory module, a tree, a gauge and a chip. That is `IconFact`, which the release rows
   of the repository use too. "IPv6 off" stands with the network: "NAT, IPv6 off".
   4 under the facts, the options that are on: one line of `bodySmall` in `onSurfaceVariant`, the
   names separated by commas. It wraps and never ends in "+3", since the card is the place to learn
   what a container may do. No label in front, and no line when nothing is on. The names are as short
   as they stay clear ("HW access"), and nothing is said twice: hardware access includes the GPU, so
   "GPU" stands there only without it. The text is built once per container, not while scrolling.
   The PID and the hostname are not on the card: Container info has the hostname.
2. **Buttons.** Start alone, filled. Or Restart, tonal, then Stop, neutral. While the container is
   changing, the same buttons stay in place, disabled. Stop turns into Start and back, see below.

Tapping the info of a running container opens Container info. A stopped one has nowhere to go.

**Start, Stop and Restart never cover the screen.** No dialog opens and nothing on the card moves:

- The ring turns around the distro icon and the word changes. That is the only sign of progress: no
  bar, no loading indicator.
- The buttons stay as they are and the row fades to `0.38f`, keeping its colours. The three dots are
  disabled too, and an open menu closes.
- The log button blinks, to say there is something to watch: a 40dp `secondaryContainer` circle
  behind the icon fades in and out, 1.4 s a cycle, with the icon in `onSecondaryContainer`. It is a
  slow fade, never a flash.

```kotlin
// From 0 to 1 on purpose: with animations off, Compose jumps to the target, so it stays lit
val blink by rememberInfiniteTransition(label = "log").animateFloat(
    initialValue = 0f,
    targetValue = 1f,
    animationSpec = AnimationUtils.blinkSpec(), // 700 ms each way, reversing
    label = "blink",
)
```

A container boots in under a second, so the app never makes up steps ("Setting up networking") to
fill the time. The log shows what the backend printed and nothing else.

**Stop becomes Start.** When a container has stopped, Restart closes and Stop widens over the whole
row while it turns into Start. When one has started, the same thing runs backwards and Start splits
in two. Neither the row nor the card changes height.

```kotlin
// 1 is Restart and Stop, 0 is Start alone
val split by animateFloatAsState(
    targetValue = if (running) 1f else 0f,
    animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    label = "split",
)

Row(Modifier.graphicsLayer { alpha = dim }) {
    if (split > 0f) { // weight() throws on 0, and a closed button must not be there to tap
        RestartButton(
            enabled = running && !busy,
            modifier = Modifier
                .weight(split)
                .graphicsLayer { alpha = (split * 2 - 1).coerceIn(0f, 1f) },
        )
        Spacer(Modifier.width(8.dp * split))
    }
    StartStopButton(split, running, enabled = !busy, modifier = Modifier.weight(1f))
}
```

- Stop and Start are **one button that stays in place**, not two that swap. Its container goes from
  `surfaceContainerHighest` to `primary` and its content from `onSurface` to `onPrimary`, with
  `lerp` on `split`. The two labels, each with its icon, lie on top of each other and cross-fade.
- TalkBack hears one label: the one on its way out has its semantics cleared.
- Labels never wrap or ellipsize while they move: `maxLines = 1`, `softWrap = false`, and the button
  clips them.
- It runs when the container has really changed, never at the tap. The new state and the end of the
  action reach the card together, so nothing lights up twice. A restart has no transition, because
  the buttons are the same before and after. With animations off, the buttons just switch.

**When it fails,** the word says so: "Couldn't start", "Couldn't stop". The log button takes
`errorContainer` and stays lit until the log is opened, and the word stays until the next action.
The icon shows what the container now is, so it takes the error colours only if the container is
down.

**The log button opens the log sheet,** at any time: live output during an action, the last action's
output after it. Every container has its own log, and a new action clears the old one. There is no
log for the whole app. `LogSheet` is a `DsBottomSheet` about two thirds of the screen tall:

- The container's name, `titleLarge`, over a `bodyMedium` line: "Restarting now", then "Restarted at
  17:54". A close button at the end.
- The output in `TerminalConsole`, on a row card, following the last line.
- Clear and Copy, two text buttons. Nothing else, and no way to the console. Both are disabled when
  the log is empty.

The sheet can be closed while the action runs, and the action goes on. The bug report and the
requirements check use the same sheet, and there it **cannot** be closed until the work ends: the
close button and both text buttons are disabled, the drag handle is gone, and a swipe, a tap outside
and back do nothing.

**The three-dots menu** is on every container, running or not, and replaces the long press and the
drawer: Edit configuration, Migrate to or Resize the sparse image, Export as tarball, then
Uninstall container on its own.

### Long operations

Install, export, migrate, resize and convert share one page, `OperationPage`. Start, stop, restart
and uninstall do not use it. **Which log goes where:** normal work has the log sheet, work that must
not be interrupted has this page.

**Nobody leaves it while it runs.** It covers the whole screen, with no close button, no back, no
tabs, and the line at the bottom says "Keep Droidspaces open until this ends". Do not offer
running it in the background: that was asked and turned down.

From top to bottom:

1. The `DistroIcon`, what runs in `titleLarge` ("Installing"), and the container's name under it.
2. The flat bar, 16 from the edges.
3. The log, which takes what is left: a `surfaceContainer` block, radius 20.
4. The line, or the button.

- **Done:** the bar fades and keeps its place, the word becomes "Installed", and a filled Done
  fades in where the line was. Nothing else moves, and back does the same as Done.
- **Failed:** the icon takes the error colours, the word becomes "Couldn't install", and the reason
  stands once in a red box above the log, which leaves it out. Close and Copy logs are the two
  text buttons, and Copy logs copies the reason too.
- **The log is clean.** Only real errors are red. Version lines and whatever else a tool prints on
  stderr keep the normal colour, and there is never a stack trace.
- **The icon** comes from the repository's name for the image, else the name inside the archive,
  else the file name, else it is `DsIcons.Logo`. It is saved, so the card has it before the first
  start.
- **The dialog before it says what happens:** "Ubuntu 24.04 will be stopped, and you can't leave
  until this ends." For a stopped container: "You can't leave until this ends."
- **Notifications** are asked for at the first step towards one, before that dialog and before a
  save dialog. There is no going on without them: the other answer is Cancel, which leaves
  everything as it was.
- A new container joins the list only once it is installed.

### Panel

A group per running container, each part a row:

1. Header: `DistroIcon`, name, "Running for ...", chevron. Opens Container info.
2. IP address: label and mono value, and a fold arrow when it has several.
3. CPU and Memory side by side, each a label, a value under it in `titleMedium`, and its bar. The
   two bars line up with each other and end at the row's padding.
4. Anland desktop, with open-in-new, only while its socket is up, so a tap always has somewhere to
   go.
5. Terminal, last, as in Container info. With sessions open, the supporting text counts them.

An address nobody could read says "Unknown". In the first minute of a container the loading indicator
stands there, because a router may still be handing it out.

### Container info

The screen title is the container's name. Then, in this order:

1. Header without a chevron, with the distribution's full name, over Anland desktop, Console and
   Terminal, in that order. Each says what it is for: "Linux apps on this screen" with open-in-new,
   "Boot messages and login", "An interactive shell" or the number of open sessions.
2. **Usage**, solid: CPU, Memory, and Disk for an image container.
3. **Details**, solid: hostname, IP address.
4. Login user, over the init system's services. Services stay at the bottom, here.

**Login user** shows the picked user in mono, and a copy button that puts the login command on the
clipboard. The two small arrows are there only when there is a user besides root. A tap on the row
then opens a menu over it, read fresh from the container, with the picked user filled in and ticked.
The row never grows.

The services row counts what is running ("7 running") and goes away if there is no known init
system. It counts again every few seconds in a container's first minute, while they are still starting.

### Console

The container's own console, where its init prints the boot and where its login prompt is. It is a
row in Container info and nowhere else: not in the three-dots menu, on the Panel or in the log
sheet. It runs `droidspaces --name=NAME console`.

It is the terminal's page, below, with the container's name and one text button, "Detach", in place
of the tabs. Detach and back do the same: the container keeps running, so neither asks anything.
There is no label for attached or booting, and no stop button.

Boot messages are laid out for 80 columns, so its text is as large as 80 columns allow, and never
larger than the size from the settings. A pinch sets another size until the page is left.

Once the container has stopped, its last lines and the backend's own word on it stay on the page until
the user leaves.

### Terminal

The terminal gets the room. Everything around it is as low as it can be, and it runs from edge to
edge.

- **Colours:** `background` and `onSurface`, so it follows the app, light and AMOLED included.
  "Terminal dark mode" in its settings makes this page black in every theme. On a light page the 16
  terminal colours are darker ones of our own, `AnsiColorParser.lightPageColors`, 4.5:1 as text
  (plain white 3:1), and the logs use the same. What the backend prints is never white: `C_BOLD` is the page's own colour.
- **Title row:** 48 tall: back, the container's name in `titleMedium`, and a plus for a new tab.
- **Tabs:** `SecondaryScrollableTabRow`, 40 tall, words with a line under the open one and a small
  cross on each. No bubble around a tab. A divider closes the bars off from the terminal.
- **Keys:** two rows of seven under it, 36 tall, plain on the screen colour, a held key in
  `secondaryContainer`. Esc, /, -, Home, up, End, PgUp over Tab, Ctrl, Alt, left, down, right, PgDn.
  / and - show their second sign, \ and |, small in the corner.
- **Keyboard button,** only with "Open keyboard on tap" off: theme colours, like everything here.
- **Notifications** are asked for when a terminal opens, not when the app starts, and again at the
  next one until they are allowed. Without them no terminal and no console opens: Cancel goes back.
  The terminal's notification has "Keep awake" or "Let sleep", and "End sessions".

### Services

`InitServiceScreen`, for all four init systems: a search bar, filter chips with their counts, then
one group of rows. A row is the unit name in `MonoMedium`, its description, stopped services
included, and a three-dots menu that holds every action. A swipe on the list moves to the next
filter.

- **It opens with the list its container's page has read,** or waits for the one that page has begun,
  so the count and the list never load twice. The refresh button reads anew.
- **No status colour, no pill, no red.** Under Running, all of them run. Where a filter mixes states
  (Enabled, Static, All) the row opens with the word: "Stopped, OpenSSH server".
- **Enabled counts every enabled service,** the running ones too.
- **"Running, not enabled"** is what was "Abnormal". It is nothing red, only worth knowing.
- **The menu** has only what applies, in short words: Start or Stop, Restart, Reload, Enable or
  Disable, Mask, Inspect unit, View logs, Edit override. A masked unit has two: Unmask and Inspect
  unit.
- **Runit** has no "Running for". A second line says only what is unusual, "Doesn't run at boot",
  and the menu has "Run at boot" or "Don't run at boot".
- **An action** shows the small dialog that cannot be closed, "Stopping docker.service...", then a
  snackbar, "docker.service stopped". When it fails, a dialog shows what the init tool printed, with
  View logs on systemd. The list is read again either way, so it is always true.
- **No answer in time** is a page of its own with Retry. It is not "no init system".

**Inspect unit:** properties, then the status, then the dependencies, which can run to pages.
Values are for people: "5.3 MB", "84 ms". **Logs:** a text button in the bar says "100 lines", and
its menu ticks the current choice. **Copy logs**, a text button under the log, takes them all. The
text cannot be selected, because Compose crashes on a selection in a `LazyColumn`. **Edit
override:** deleting it, and leaving with unsaved text, both ask first.

### Bars

**Bottom bar:** `NavigationBar`, 80 tall, in the row colour: Home, Containers, Panel. The selected
label is `onSurface`. The Containers icon is `DsIcons.Logo`, the app's own mark. It is never
swapped for a generic one, here or anywhere else the UI means a container. Tab content scrolls
under the bar and pads for its measured height, never a fixed dp: three-button navigation makes it
much taller than gestures do.

**Top bar:** one shared `DsTopBar(title, onBack, actions)`. 64 tall, `titleLarge`, start aligned,
the screen colour, also while content scrolls under it. Tabs show their name, Home the
app's, and the settings button, no logo.

### Add button

One per screen, bottom end, 16 from the edge and 16 above the bottom bar, in `primaryContainer`
with a 16 radius. `FloatingActionButtonMenu` brings its own 16dp padding, so the caller adds only
the bar's height.

It opens a menu: `ToggleFloatingActionButton` in a `FloatingActionButtonMenu`, as
`ui/screen/ContainersScreen.kt` does today. Never two floating buttons, never a small one stacked
on a large one. Two to six items, each an icon and a short label, the most used nearest the thumb.
It closes on the toggle, on back, on picking an item, and on a tap behind it, and `rememberSaveable`
keeps it through rotation. The toggle has a `contentDescription` and a `stateDescription`, and the
last item a "Close menu" action, because TalkBack reaches the toggle first. The open menu keeps the
component's own look: items in `primaryContainer`, the open toggle round and in `primary`.

### Menus

`DsMenu`, a `DropdownMenuPopup` holding one `DropdownMenuGroup` per kind of action: radius 16,
`surfaceContainerHighest`, 4 between groups, Material's shadow. Items are 48 tall at least, a 24dp
icon in `onSurfaceVariant` and a `bodyLarge` label.

What deletes goes last, alone in its own group, icon and label in `error`. It still asks first.

In a menu that picks a value, the current one is filled in `secondaryContainer` with a tick. It
opens over the arrows that stand for it at the end of its row, so the row's label stays to read. A
long one stops at six and a half values and scrolls inside.

A menu of actions shows every one of them. Only when the window has no room for that does it stop,
in the middle of an item, and scroll inside.

### Search and filters

`DsSearchBar` is a 56 tall full-radius bar in the row colour, with the search icon and a clear
button once there is text. Filters are Material's `FilterChip` as it comes: its own outline
on the screen colour, and the picked one filled in `secondaryContainer` with a tick before its
word. The count comes after the word ("Running 7"). They scroll sideways out to the screen's edge.

### Settings screens and forms

Settings, the container config form and every page of it are the same thing: `GroupHeader`,
`SettingsGroup`, rows.

| Setting needs | Row |
| --- | --- |
| On or off | `SwitchItem` |
| One of a few options, each worth a line | `RadioRow` in a `selectableGroup()` group, radio in the leading slot |
| One of a few short words | A connected button group, see Buttons |
| One of many options | `DsDropdown` in a `GroupField` |
| Free text | `OutlinedTextField` or `MonoField` in a `GroupField` |
| A number on a range | `DsSlider` in the switch's own row, starting at 72, its value in `titleMedium` above |
| A list, related fields, or more than fits a row | `NavRow` to a page |
| Something to know, nothing to set | `FactRow` |

- **A control that depends on a switch** belongs to the switch's row: it expands inside the same
  block, with no gap between them.
- **Fields** are Material's own `OutlinedTextField`, default colours, radius 16: `outline` at rest,
  `primary` when focused, `error` when wrong. The label is always there. The line under it is the
  hint, and turns into the error; an error says what would be right.
- **An empty field is not wrong yet.** It turns red with a wrong value, or when somebody leaves
  without a value that is needed. Until then only the confirm is disabled.
- **An editable list** is a group of `EntryRow`s, delete at the end, with a tonal "Add ..." button
  under the group and outside it.
- **Values that belong together** are one row with all of them ("Interface eth1, name lan") and a
  sheet with the fields, as the gateway's LAN has.

**Page, sheet or dialog.** A page is for an option with structure of its own: a list, several
fields, a draft. A sheet adds one item to the list that stays in view behind it, or edits a few
values of one row. A dialog is a decision that blocks: a confirmation, a typed phrase, a short pick.

Every page is a `DraftPageScaffold` and edits a draft. Leaving keeps the draft unless the page's
own rules fail: then back, from the arrow or the system, asks "Discard edits?", so no page leaves
broken settings behind. A list that can be saved in one piece, like the boot order, has a Save
button. Privileged mode is the one page with a button, because turning a flag on needs the typed
phrase first, and back there never keeps the draft.

**Settings.** Texts are one short line. The warning about mount systems opens under "Add to system
path" only right after it is turned on, and is gone the next time Settings opens. If the path could
not be added, the switch goes back and a snackbar says why. The accent colours are one row of
swatches that scrolls sideways. Under the terminal's font size, two sample lines show the font and
the size.

### Install wizard

Pages like any other: a top bar, groups, one bottom action that names what comes next ("Next:
storage"), and on the last page the act ("Install container"). No step dots and no progress bar for
steps.

The order: the add button, then Repository or Install from file, the note about settings that came
with the archive if there are any, name and hostname, container type, configuration, storage,
summary, and the operation page. The note comes first because the name and the type are already
filled in too.

- **Storage:** what the check found is a colored box under the locations: green for a good place,
  yellow where only an image works, red where nothing does. A blue box above the switch says why an
  image is recommended.
- **Summary:** a `RowIcon` per setting, its name small and the choice in `titleMedium`, or in mono
  if a machine wrote it. Then groups "Turned on", "Limits" and "Paths and ports". What is off is
  not listed, and nothing has a tick.
- **Container type:** the wizard lists everything an unprivileged container cannot do. When an
  installed one is converted, "What is turned off" lists only what is on in it.

### Repository

`RootfsRepoSheet` works as it always has, button for button. Only the look is new.

A card per image, built like a container card. **Info:** the distro's icon in a `RowIcon`, the
name, the developer, the description, then size, architecture and date in one line, each with a
small icon. **Button:** Download, tonal, then a neutral Cancel while it downloads, and Install,
filled, once it is here. After a failure it is Retry, tonal.

- The wavy bar, or "Failed", takes one line right above the button. The developer's name never
  moves, and there is no "Ready", because Install already says it.
- A description stops after two lines and opens with a tap.
- In Manage repositories, a feed that could not be loaded says so under its address.

### Dialogs and sheets

Every dialog is `DsDialog`, radius 28, `surfaceContainerHigh`, no outline, 560 wide at most, and it owns the layout:
the bound that keeps it on screen, the scrolling body, the keyboard. The reasons are in the file.
What callers must know:

- **Actions go in the `footer` slot, never in the content.** A `Column` measures its children in
  order against the space left, so actions below a scrolling body are squeezed to nothing in
  landscape. The footer is measured first.
- Never set a width, padding, scroll or `imePadding()`.
- A body built on a `LazyColumn` passes `scrollableContent = false` and weights the list.
- The title comes first: `titleLarge`, start aligned. Only Uninstall has an icon beside it, the red
  warning sign.
- The footer is `DialogFooterRow`, two text buttons at the end edge, see Buttons. One action is one
  text button.

**`DsBottomSheet` has one build:** the drag handle, a title, a line of help, the content on row
cards, the footer. "Add bind mount" is the model. It stops below the status bar and skips the
half-open state.

Rows and logs inside a dialog or a sheet are the same as anywhere, on the same `surfaceContainer`.

**Nothing that grows leaves the screen.** A list in a dialog, a sheet or a menu has a height of its
own that ends in half a row, so it shows that it goes on, and scrolls inside with a scrollbar.
Title, fields and buttons stay in view, also with the keyboard up. Three and a half rows where
fields stand under the list, six and a half where it is alone.

**What cannot be undone** asks for the name or a phrase in a `ConfirmPhraseField`. It turns red at
the first letter that does not match, not at the first letter, and the confirm waits for all of it.
What to type stands above the field.

Uninstall keeps its small dialog that cannot be closed while it works, and opens the log sheet if it
fails.

### Empty, loading and error states

One layout, `EmptyState`, centred on the screen: a 64dp icon in `onSurfaceVariant`, a `titleLarge`
title, one `bodyMedium` line, and one tonal button if there is something to do about it. Text is
centred here, under the loading indicator of a page, in the line at the bottom of a long operation
and on the pages made of `SetupHero.kt`, and nowhere else.

- Empty says what would be here and how to get it: "No containers run at boot", then "Turn on Run at
  boot in a container's configuration to see it here."
- An error says what failed and offers the way out. Icon and text keep the same quiet colours; the
  words carry it. No answer and nothing there are two different pages.
- Loading is under "Waiting" in Motion.

Snackbars are `showSuccess` and `showError`, 16 above the bottom bar, and above the add button where
there is one.

### Logs and code

- **A log** is `MonoSmall` on `surfaceContainer`, radius 20, 16 inside, on a page and in a sheet
  alike. Lines wrap. Only real errors are red.
- **Code** (a kernel config, a unit's status) keeps its columns: it never wraps and scrolls
  sideways. Inside a row it stands in a block of its own, `surfaceContainerHighest`, radius 16.

### Setup flow and requirements

Welcome, the root check and the backend installer keep `SetupHero.kt`'s geometry, so the hero, the
title and the button never move between pages: a 240dp hero box, then the text block, then the
button. The hero keeps its Material shape, in `primaryContainer`, `warningContainer` or
`errorContainer`.

- **Welcome** is eight pages, "1 of 8" at the top and a row of dots at the bottom. Next and a swipe
  turn the page, and only the eighth opens the root check. Nothing skips them. Page 4 is "Real init
  systems" and names all four: systemd, OpenRC, runit and SysVinit.
- **In a short window** the hero is 48 and the title `titleLarge`, or the words would stand below its
  edge.
- **Root denied:** "Allow Droidspaces in your root manager, then restart the app.", with Restart
  the app, and Skip as a text button under the text. The restart is needed, because the app keeps
  the shell that was refused.
- **Backend install failed:** Try again is the only button in the first setup, because nothing
  works without a backend. On a phone that is already set up, Continue is a text button under the
  message.
- **Reboot recommended** is a blue box under the text.

**Requirements** is a group of two rows, "Kernel 4.19 and older" (Non-GKI) and "Kernel 5.4 and
newer" (GKI), over Check requirements. Each opens in place to its kernel options in a code block,
with Guide, which has open-in-new, and Copy inside the block, always in reach. An open block goes
down to the button and scrolls inside. On a low screen it keeps a readable height and the page
scrolls.

### Icons

`Icons.Outlined`, 24dp. `Icons.Filled` in two places only: the selected tab and the state card. 20dp
inside a button. The icon names in this file are Material's; one the library lacks goes in
`DsIcons` as a vector, never as a new dependency.

One meaning, one icon, on every screen. `DsIcons.Logo` is a container or the daemon,
`DsIcons.Zygone` Zygone, `R.drawable.ic_disk` a disk image, `Terminal` a terminal,
`DesktopWindows` Anland, `Cable` the console, `Tag` root access. The logo also stands for Android
storage and for a distro nobody could name.

## Do's and Don'ts

- Do reach for the shared component before building from these values.
- Do put a gap only where the next thing starts. Don't draw one through facts about one thing.
- Don't draw a border, add a shadow, or use a `HorizontalDivider` outside the terminal's bars.
- Don't use a status dot, a status pill, or colour without the word.
- Do write Anland out, and keep the Droidspaces logo for containers.
- Don't make Stop red. Red is for damage, failure, danger, wrong values and deleting.
- Do pick a box's colour by its meaning, and put a wrong value in red where it stands.
- Don't put a filled button beside a text one, or split a footer into two halves.
- Don't let anybody leave a long operation, and don't empty a list to refresh it.
- Don't hardcode a hex colour, an sp size, a weight or a radius. The theme has it.
- Don't put an alpha on text, except disabled or from an earlier visit.
- Don't animate for show, and don't let anything bounce.
- Do start text at 16 or 72, and nowhere else.
- Do put a dialog's actions in the `footer` slot.
- Do keep everything tappable at 48dp or more.
- Do check every screen at 240x320, in landscape with the keyboard up, in light, dark and AMOLED,
  and with the font at its largest.
- When a rule does not fit, say so in the PR and leave a comment at the site saying what the
  deviation buys. An undocumented deviation is drift, and the next contributor will "fix" it.

## Decided exceptions

Looked at, deliberately left alone. Do not re-open these without a reason the original one misses.

- **Rows are ours, not `SegmentedListItem`.** In material3 1.5.0-alpha18 it has no version without
  a click, it takes its corners from an index and a count, so a row that comes and goes breaks
  them, a group of one gets 4dp corners, and it leaves 12 after the icon instead of 16. The shared
  rows already handle wrapping, TalkBack and disabled states. The gap is ours too, `GroupGap`, with
  the 2dp of its `ListItemDefaults.SegmentedGap`.
- **The terminal's keys are 36 tall and its tabs 40.** Both are under the 48dp floor, for the rows
  of text they leave: 45 on a 1080x2400 phone. A key is a seventh of the screen wide and has no gap
  to its neighbours.
- **The setup button's disabled colours equal its enabled ones.** It is disabled only while a check
  or an install runs, and greying it out for that moment reads as a flicker.
- **The unit detail, journal and override editor titles** are `titleMedium`. They show systemd unit
  names, which are long, so `titleLarge` would only ellipsize sooner. The terminal's and the
  console's title is too, for the room.
- **Drawn another way, and turned down.** Do not bring these back: status dots; ticks in the
  summary; a bubble around a terminal tab; the terminal without its title row; a segmented login
  user; filled buttons in a dialog; leaving a running operation.
- **No predictive back.** Built with nothing but Navigation Compose's own support, tried on a phone
  beside the build without it, and turned down: the app feels more premium without.
- **Stays as it is today.** The folder picker opens at the root of the phone and says "Empty
  directory", also for a folder it could not open, and nothing explains its disabled Select folder.
  The hostname starts empty in the wizard, and the sparse image part of the storage page stays in
  view. The form's title is "Edit container: Ubuntu 24.04". Closing a terminal tab says "OK".
