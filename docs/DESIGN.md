# DarkChamber — Design System

> The visual language of the app. Normative for all UI work; tokens here map 1:1 to code in `core:designsystem`.
> Companions: [`ARCHITECTURE.md`](./ARCHITECTURE.md) §1 (where the module lives),
> [`THREAT_MODEL.md`](./THREAT_MODEL.md) (copy may never promise more than it allows).

## 1. Concept

The imagery comes from the darkroom, not from "cybersecurity." Three ideas carry the system:

- **The chamber** — dark is the native state: a warm, sealed near-black, like the inside of a bellows camera.
  Protective, not ominous; not blue-black "hacker dark".
- **The safelight** — the one accent is darkroom amber, the lamp you work by *without exposing the film*.
  Amber marks interaction and attention, so it also marks exposure (unlock, export, opening outside the vault).
- **The aperture** — the one signature element (§7). Nothing else gets decorative treatment.

**Register:** calm, precise, honest. A utility, not a spectacle. When in doubt, remove one thing.

## 2. Color

Tokens are semantic; components never reference raw hex. Both themes hold WCAG AA (≥ 4.5:1 body text,
≥ 3:1 large text and UI icons).

### 2.1 Dark theme — "the chamber" (default)

| Token             | Hex             | Use                                                                  |
|-------------------|-----------------|----------------------------------------------------------------------|
| `background`      | `#131110`       | app background (warm near-black)                                     |
| `surface`         | `#1C1917`       | cards, sheets, bars                                                  |
| `surfaceRaised`   | `#26221F`       | dialogs, menus, raised cards                                         |
| `outline`         | `#3B3632`       | hairline borders, dividers                                           |
| `textPrimary`     | `#EDE7DE`       | primary text (warm paper-white)                                      |
| `textSecondary`   | `#A79E93`       | secondary text, captions                                             |
| `accent`          | `#E3A144`       | safelight amber — CTAs, focus, active states, links                  |
| `onAccent`        | `#201300`       | text/icons on accent                                                 |
| `accentContainer` | `#3D2C0F`       | tinted chips, selected states; pair with `onAccentContainer #F1C67E` |
| `sealed`          | `#8FB896`       | encrypted/protected status (calm sage)                               |
| `sealedContainer` | `#1F2E23`       | "encrypted" badges; pair with `sealed` text                          |
| `danger`          | `#E06A5E`       | destructive: shred, panic wipe, integrity failure                    |
| `onDanger`        | `#2B0906`       | text on danger fills                                                 |
| `scrim`           | `#000000 @ 60%` | behind dialogs/sheets                                                |

### 2.2 Light theme — "the print room"

Neutral photographic paper, not cream; the amber deepens to hold contrast.

> **Built, not yet reachable.** `darkChamberLightColors()` exists and is tested, but nothing selects it: the app
> is dark-only, and Android's system bars are pinned light-on-dark to match. A theme switch waits for the settings
> screen. This table is the contract for that work.

| Token             | Hex             | Use                                                          |
|-------------------|-----------------|--------------------------------------------------------------|
| `background`      | `#FAF9F7`       | app background                                               |
| `surface`         | `#FFFFFF`       | cards, sheets, bars                                          |
| `surfaceRaised`   | `#FFFFFF`       | dialogs (elevation separates, §5)                            |
| `outline`         | `#E2DED8`       | hairline borders, dividers                                   |
| `textPrimary`     | `#1C1917`       | primary text                                                 |
| `textSecondary`   | `#5F594F`       | secondary text, captions                                     |
| `accent`          | `#7A5200`       | safelight deep — CTAs, focus, links                          |
| `onAccent`        | `#FFFFFF`       | text/icons on accent                                         |
| `accentContainer` | `#F4E3C2`       | tinted chips/selected; pair with `onAccentContainer #4A3200` |
| `sealed`          | `#2E6B44`       | encrypted/protected status                                   |
| `sealedContainer` | `#DCEBE0`       | "encrypted" badges                                           |
| `danger`          | `#B3372C`       | destructive actions                                          |
| `onDanger`        | `#FFFFFF`       | text on danger fills                                         |
| `scrim`           | `#1C1917 @ 40%` | behind dialogs/sheets                                        |

### 2.3 Semantic rules

- **Amber = light = attention.** Unlock actions, focus rings and exposure warnings ("this file is leaving the
  vault") all use `accent`. No separate warning-yellow.
- **Sealed green only where content is truly protected.** It is a status, never decoration.
- **Danger red only for irreversible acts** (crypto-shred, panic wipe) and integrity failures.
  A destructive confirmation pairs a red action with a neutral cancel; never two red buttons.
- Media surfaces (photo, video) sit on pure `#000000` in any theme.

## 3. Typography

One superfamily, two voices: **IBM Plex Sans** for UI, **IBM Plex Mono** for machine truth. The pair shares one
design, is SIL-licensed (GPL-compatible), and has **IBM Plex Sans Bengali** for Bangla.

> **Not bundled yet.** The roles below are built with these sizes and weights, but fall back to the platform's
> sans and monospace until the Plex font resources land.

**Mono is a meaning, not a style:** recovery keys, fingerprints, hashes, version strings and the scrubber's diff.
If the user might check it character by character, it is mono; nothing else is.

| Role         | Face / weight      | Size / line      | Use                                                    |
|--------------|--------------------|------------------|--------------------------------------------------------|
| `display`    | Plex Sans SemiBold | 32 / 40          | onboarding, empty states                               |
| `titleLarge` | Plex Sans SemiBold | 22 / 28          | screen titles                                          |
| `title`      | Plex Sans Medium   | 18 / 24          | section headers, dialog titles                         |
| `bodyLarge`  | Plex Sans Regular  | 16 / 24          | primary reading text                                   |
| `body`       | Plex Sans Regular  | 14 / 20          | default UI text, list items                            |
| `label`      | Plex Sans Medium   | 12 / 16          | buttons, tabs, badges (sentence case — never all-caps) |
| `caption`    | Plex Sans Regular  | 11 / 16          | timestamps, helper text                                |
| `mono`       | Plex Mono Regular  | 14 / 22, +0.02em | keys, hashes, diffs                                    |
| `monoKey`    | Plex Mono Medium   | 18 / 28, +0.08em | recovery-key display (grouped: `XXXX-XXXX-…`)          |

No thin or light weights anywhere — they read as fragile.

## 4. Shape & corner radii

Rounded enough to feel handheld, never bubbly.

| Token        | Value  | Use                                                         |
|--------------|--------|-------------------------------------------------------------|
| `radiusSm`   | 6 dp   | thumbnails, chips, text fields                              |
| `radiusMd`   | 10 dp  | buttons, list cards                                         |
| `radiusLg`   | 14 dp  | cards, dialogs                                              |
| `radiusXl`   | 20 dp  | bottom sheets (top corners)                                 |
| `radiusFull` | circle | aperture elements only: shutter button, lock indicator, FAB |

**The full circle is reserved for the aperture family (§7).** Its rarity is what makes it read as the brand: a dot,
ring or tick that is not an aperture element uses a rounded square.

## 5. Elevation & shadows

- **Dark theme: no shadows.** Depth comes from surface steps (`background → surface → surfaceRaised`) plus a 1 dp
  `outline` hairline on raised elements. Material's tonal-elevation tint is off: surfaces are exactly the tokens.
- **Light theme: three soft shadow levels**, low-alpha and tight:
    - `e1` cards: y 1 dp, blur 3 dp, `#1C1917 @ 8%`
    - `e2` sheets/menus: y 4 dp, blur 12 dp, `@ 10%`
    - `e3` dialogs: y 8 dp, blur 24 dp, `@ 14%`

## 6. Spacing & layout

- 4 dp grid: **4, 8, 12, 16, 24, 32, 48** (`spaceXxs … spaceXxl`).
- Screen margins 16 dp (compact) / 24 dp (≥ 600 dp). Minimum touch target 48×48 dp.
- Vault grid: 3 columns on compact screens, 2 dp gutters (dense, like a contact sheet), square-cropped
  thumbnails, `radiusSm`.

## 7. The signature: the aperture

One motif, three appearances, nowhere else:

1. **Lock state indicator** — an iris, *open* while the vault is unlocked, *closing* on lock. Open iris = session
   live.
2. **Shutter button** — `radiusFull`, 72 dp, `accent` ring on `surface`; a press is a brief iris blink.
    - Video: the state sits inside the ring, in `accent` — a filled dot when ready, a small soft-cornered square
      (the stop) while recording.
    - While recording the ring breathes slowly (full to three quarters over 1.6 s); reduced motion keeps it still.
    - No red: amber is already the colour of exposure, and a recording is one.
    - A record held back by a clip still saving is drawn disabled and says why to a screen reader.
3. **Unlock progress** — while keys unwrap, the iris opens from closed; on failure it stays shut and shakes 2 px.

The app icon is the closed iris on chamber black — the seal itself.

## 8. Motion

Motion explains state, never decorates.

| Token        | Value  | Use                             |
|--------------|--------|---------------------------------|
| `motionFast` | 120 ms | presses, toggles, focus         |
| `motionBase` | 200 ms | navigation, dialogs, iris blink |
| `motionSlow` | 320 ms | lock/unlock iris, sheet slide   |

- Standard decelerate easing.
- **Lock is never animated slower than `motionBase`**, and never delays the teardown: the crypto locks first, the
  iris catches up.
- **Reduced motion** (the OS setting) replaces motion with cross-fades.
- **Unlocked screens slide** at `motionBase`, inside the platform's predictive back, so the user's gesture drags
  the outgoing screen. The animation owns the back pop: the navigation stack must not also handle back, or one
  gesture pops two screens.
- **Entering the unlocked vault cross-fades; leaving it is not animated.** This is a security rule, not style:
  teardown zeroizes the keys and purges decrypted scratch *before* the gate reports locked, so an exit animation
  would keep drawing decrypted content the session no longer has. Under reduced motion the entry is instant.

## 9. Iconography & imagery

- **Material Symbols rounded**, one set and never a mix, kept as `ImageVector`s copied unchanged from the exports
  (filled outlines on a 24 dp grid).
- Prefer photographic vocabulary: iris for lock, film frame for vault items, contact sheet for grid, darkroom tray
  for import.
- **No security clichés:** no glowing padlocks, no shields, no green matrix. The only lock imagery is our iris.

## 10. Component notes

- **Buttons:** filled = `accent`/`onAccent` (one per screen, the primary action); tonal = `accentContainer`; text
  buttons for the rest; destructive = filled `danger`, always paired with a neutral cancel.
- **Screen protection is whole-app**, set by the platform hosts, not a per-screen wrapper
  ([`ARCHITECTURE.md`](./ARCHITECTURE.md) §7). Every window the app opens calls `ExcludeFromPlatformStructures`.
- **Exposure moments** (export, open in, share): amber banner and an explicit verb ("Decrypt and share"), never
  a generic "OK".
- **Empty states:** an invitation to act ("Take your first photo" / "Import files"), display type, at most a
  quiet illustration.
- **A tile with only its type badge is an ordinary tile, not a broken one.** Only images get a preview; a PDF, a
  note, an audio file or an image the decoder declines all look like this. So: no warning colour, no placeholder
  frame, no retry. Only the unverifiable tile (metadata would not open) reads as wrong.
- **Album tiles:**
    - the same square media slot as an item tile, the newest item as cover, the name and a count beneath;
    - the "Album" marker sits in the media slot's corner, not the tile's;
    - **no padlock, no shield** — an album organises, it does not protect;
    - a name that will not open takes the `danger` outline and the wording an unverifiable item uses.
- **The unfiled entry is not an album tile:** no cover, no count, no marker. It is a view, not a thing to rename
  or delete.
- **Nothing in the album surface is styled destructive.** Deleting an album destroys no files (they become
  unfiled); red there would scare users off a harmless act. Red is for shredding.
- **Recovery-key screen:** shown once; `monoKey` groups on `surfaceRaised`, one screen, no competing actions; the
  copy says plainly that loss is unrecoverable.

## 11. Voice

- Sentence case everywhere, buttons included.
- Plain verbs that say what happens: "Encrypt 3 files", "Shred forever", "Unlock".
- Errors say what happened and what to do next; never apologize, never "oops".
- The threat model's honesty rules apply to every line: the shredder's external-file mode says "reduces the chance
  of recovery", never "permanently erases".
- **Filing is a "move", never an "add".** An item is in one album at a time; "Add to album" implies a second copy.
- **Taking an item out of an album is not "removing" it.** Name where the items end up. Deleting an album says the
  items are kept and where they went, never that it frees space or deletes anything.

### Where copy lives, and how a sentence is written

Every line the app shows or speaks is a string resource in the drawing module's
`composeResources/values/strings.xml` (`:app`, `:feature:vault`, `:feature:camera`); the iOS permission prompts
are in `iosApp/iosApp/en.lproj/InfoPlist.strings`. English only so far; a translation adds a `values-<language>`
file per module (and a `<language>.lproj`) and changes no Kotlin. How code reaches them:
[`engineering/PATTERNS.md`](./engineering/PATTERNS.md) §6.

Rules that keep a sentence translatable:

- **One sentence = one resource**, with arguments for what varies. Never glue words in code, and never change
  case in code — a second form is a second resource.
- **Exactly one and zero are their own sentences** ("Delete this file?" vs "Delete 3 files?"), chosen in code,
  because a plural's `one` is not "exactly one" in every language (in Bangla it covers 0 and 1).
    - Use `<plurals>` only where the number is printed and the sentence keeps one shape for every count.
    - "2 of 3 originals deleted" is a plural keyed on the number the noun agrees with.
- **Numbers arrive already written** (counts, sizes, times, speeds) through `Numbers` in `core:designsystem`.
  Units and relative ages ("MiB", "just now") are words, so they are resources too.
- **Never translate what the user wrote** (album and file names) or what the app stores (the camera's file
  names).
- **A comment above each resource or group** says where it appears and what its arguments are. Write invisible
  characters as entities (`&#160;` no-break space, `&#8722;` minus).
- **Honesty rules are tested on the words a user reads**, not on which resource was picked
  ([`engineering/TESTING.md`](./engineering/TESTING.md) §9).

## 12. Accessibility floor

- AA contrast on every token pair, to be checked by a test, not by eye.
- 48 dp targets; visible focus (amber 2 dp ring).
- TalkBack/VoiceOver labels on every aperture element and icon — custom drawings *must* carry a content
  description, unless the control's own text already says it.
- Reduced motion honoured (§8).
- Once the light theme ships: follow the system by default, with an in-app override.
