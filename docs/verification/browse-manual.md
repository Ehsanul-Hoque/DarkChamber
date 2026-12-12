# Manual verification — browsing the vault

> Scope: finding things. The controls row above the grid (order, and search by name), what an empty result
> says, the crumb naming the listing you are on, the badge naming an item's album, the navigation animation,
> and how the gate enters and leaves. [`albums-manual.md`](./albums-manual.md) covers what albums *are*; this
> covers reading a vault that has grown. Run at release, and whenever the listing stage, the browse controls or
> the navigation animation changes. Setup and sign-off: [`README.md`](./README.md).

## What must be true

A build that fails any of these is not releasable.

1. **A search never hides a damaged item silently.** An item whose metadata will not open has no name to
   match, so a query cannot include it — and the count left out is shown while the search is open. Dropping
   those rows quietly would make tampering invisible ([`THREAT_MODEL.md`](../THREAT_MODEL.md)).
2. **No query and no name reaches a log line.** A query is a fragment of a file name, so it is vault content.
3. **An empty grid never claims the vault is empty when it is not.** No match, an unreadable listing, an empty
   album and an empty vault are four different sentences. The wrong one tells someone their files are gone.
4. **Ordering and searching claim no more than they do.** Name order is a case fold, not locale collation; a
   search covers names on the current listing only; the finished-import offer says what *may* be hidden, with
   no number.
5. **Leaving a screen takes one step; leaving the app takes two.** One back press or gesture goes back exactly
   one screen. At the vault's own grid, the first press shows a notice — a second press leaves, and leaving
   locks the vault — and only a second press soon after leaves. The notice may not suggest the session
   survives leaving.
6. **Locking is not animated.** The unlocked screens leave at once, because the keys are already gone.
7. **No window hands its text to another process.** Android builds a structure of the foreground window for
   autofill and content capture, which run in other processes; the secure-window flag does not cover that.
   Every window the app opens — the host, each dialog, each menu — excludes itself, because its text is vault
   content: a search, an album name, the passphrase.

## What is already automated (run these first)

- **`./gradlew :feature:vault:testAndroidHostTest :feature:vault:iosSimulatorArm64Test`** — the four orders
  and their tie-breaks (including the unsigned-byte id order the catalog uses); name matching with trimming
  and case folding; damaged items last in a name order and counted out of a search; one listing subscription
  across any number of control changes; all browse copy, including what it must not say; which offer a
  finished import makes.
- **`./gradlew :core:vault:testAndroidHostTest :core:vault:iosSimulatorArm64Test`** — an item's album id on
  its listing summary, and one decrypt per album.
- **`./gradlew :app:testAndroidHostTest`** — the crumb for each of the four screens, a rename moving it, one
  pop per back, and the navigation stack leaving back to the animation.
- **`./gradlew :konsist:test`** — the security invariants.

## Before you start

You need a vault with enough items to scroll, at least two albums, some items filed and some not, and names
that differ in case and first letter (`alps.jpg`, `Beach.png`, `tax.pdf`) so an ordering mistake shows. The
layout checks need bounds from a view dump ([`README.md`](./README.md)).

## Checklist

A failure in A, F, G or L is release-blocking.

### A. A search tells the truth (properties 1, 2 and 3)

- [ ] Open the search field. The grid is unchanged until you type, and the field says it searches names.
- [ ] Type part of one name. Only matches remain, in the order already chosen.
- [ ] Type something nothing matches. The message says nothing matched **and** that only names on this screen
      were searched. It does not say the vault, album or listing is empty.
- [ ] Clear the search. Every item is back, with no filter left running.
- [ ] In a throwaway vault, damage one item's metadata, then search. That item is left out, and a line under
      the field says how many could not be read — not why.
- [ ] With the field open and empty, nothing is reported as left out.
- [ ] With the field open and **empty**, empty the listing under it (in an album, select everything and take it
      out). The message explains the empty album. It must not say names failed to match — nothing was typed.
- [ ] **No query in the logs.** With logging at its most verbose, run several searches, then search the device
      log for what you typed. Nothing — and no file name either.

### B. Ordering

- [ ] The collapsed control names the current order, readable without opening the menu.
- [ ] Each of the four orders reorders the grid, and the menu marks the one in force.
- [ ] A name order puts items whose names will not open **last**, in both directions.
- [ ] Items imported in the same second keep a stable order across order changes and visits.
- [ ] Set a name order, open an album, come back. Your order is still in force on that screen, and the album
      opened at newest first.

### C. The controls row at size (property 4)

- [ ] At the default font size: at most two controls, nothing clipped.
- [ ] At **1.5×** font size: still two controls, nothing clipped or off-screen, on all three listings. Take
      the bounds from a dump, not by eye.
- [ ] The field takes focus when it opens (no second tap), and the keyboard's done key hides the keyboard
      without clearing the query.
- [ ] Both controls are at least 48 dp tall (from the dump).
- [ ] The row is absent while the vault opens, on a listing that could not be read, and on an album that is
      gone. It is **present** when a search matched nothing, so the query can be cleared.

### D. The crumb

- [ ] The whole vault shows the vault's name alone. The album grid, the unfiled view and an album each add
      their own label.
- [ ] Inside an album the crumb is its name. Rename it from that screen: the crumb follows with no refresh.
- [ ] An album whose name will not open shows the "can't be verified" wording, not a blank.
- [ ] Give an album a very long name. The crumb truncates and the bar's actions stay on screen. Check at 1.5×
      too.
  - An album screen's bar carries only Lock; the two-action case is the whole-vault screen.
  - **Use two names of very different lengths.** Equal crumb bounds for both prove truncation; one name only
    shows it happened to fit.
- [ ] Delete the album you are looking at. The crumb stops naming it.

### E. A filed item's album

- [ ] On the whole-vault grid a filed item shows its album; an unfiled item shows nothing.
- [ ] The badge sits over the preview, not over the caption of the row below.
- [ ] In selecting mode, select a filed item. The badge and the selection mark are both visible and do not
      overlap.
- [ ] A long album name truncates inside the badge rather than spanning the tile.
- [ ] Inside an album, and in the unfiled view, no tile has the badge.
- [ ] Rename an album: the badges on the whole-vault grid follow.
- [ ] The mark beside the name reads as a stack of pictures, not a smudge. It is a 24 dp drawing shown at
      half size, so its lines land near one pixel — judge it by eye ([`DESIGN.md`](../DESIGN.md) §9). If it is
      too faint, it needs its own small drawing, not a bigger badge.

### F. Back is one step; leaving takes two (property 5)

- [ ] From an album, one back press returns to the album grid — **one** screen, not two.
- [ ] The same from the unfiled view, and from the album grid back to the vault.
- [ ] At the vault's grid, one back press stays in the app, and the notice says "Go back again to leave.
      Leaving locks the vault." Confirm by **reading the screen** — the grid still lists items and the bar
      still offers Lock.
- [ ] Press back again while the notice is up: the app closes. Reopen it: the lock screen, not the grid.
- [ ] Press back once, let the notice go, then press again. It shows the notice again rather than leaving —
      the offer lasts about two seconds.
- [ ] The same with an **edge gesture** instead of a press: one gesture shows the notice, two in quick
      succession leave.
- [ ] With items selected at the vault's grid, back only ends selecting mode. It neither leaves nor offers to.
- [ ] Android 13+: start a back gesture slowly. The screen follows your finger and releasing completes it;
      cancelling returns to where you were, one screen deep.
- [ ] With items selected **on a sub-screen**, back ends selecting mode rather than navigating, and the app
      does not go to the background (which would lock the vault).
- [ ] Turn on the system's reduced-motion setting. Navigation cross-fades instead of sliding; nothing jumps.

### G. The gate, entering and leaving (property 6)

- [ ] Unlocking fades the vault in.
- [ ] Locking from the bar **snaps**: no fade, no trace of the grid, no previews for a moment after.
- [ ] Going to the background and back shows the lock screen with the same instant change.
- [ ] With reduced motion on, unlocking is instant.

### H. A finished import the filters would hide (property 4)

- [ ] Set a name order, import a file, let the batch finish. The summary offers to show newest first; taking it
      reorders the grid and keeps the summary and its counts.
- [ ] With a search running, import a file. The summary offers to clear the search, and says what you added
      **may** not be among the results — with no count.
- [ ] With both a search and a name order, the offer is to clear the search first.
- [ ] On a newest-first grid with no search, no offer appears.
- [ ] Open the search field, type nothing, then import. No offer.

### I. The import card's two actions

- [ ] After a batch of documents, the dismiss button sits where the picker buttons were, and deleting the
      originals is a separate row at the bottom of the card.
- [ ] Record both sets of bounds. The destructive control is not within a finger's width of where
      **Add photos** was.
- [ ] The delete row reads as a control, not as another line of the summary.
- [ ] At 1.5× font size, with the delete row and an import offer both showing, the card is whole and the grid
      still scrolls clear of it.

### J. The download that carries on

- [ ] Import a file a cloud provider has not cached. While it is fetched, the card says the download carries on
      even if the import stops.
- [ ] Tap Stop during the fetch. The notice says the file is still downloading, that this cannot be cancelled,
      and that it may use data.
- [ ] In the other stages (copying, encrypting, finishing), nothing claims a download is running.

### K. At the size a vault really reaches

Use the **largest** vault you have. [`ARCHITECTURE.md`](../ARCHITECTURE.md) §5 targets thousands of items, and
a few hundred will not show the problem. The listing is sorted and filtered where it is collected, not in the
background, so the cost lands on the frame.

- [ ] Type a query one character at a time. Each keystroke appears without the field stuttering, and the grid
      keeps up. Typing latency is the measure, not scrolling.
- [ ] Change the order with the grid scrolled down. The new order arrives without a visible pause.
- [ ] Record how many items the vault held. If it struggles, report the count and the symptom.

Do not judge by eye. Reset the app's frame statistics, type a query one character at a time, and read them
back. Record the share of janky frames, missed vsyncs and the 99th-percentile frame time, at two vault sizes so
the slope shows. Scroll the same listing as a control: if scrolling is clean and typing is not, the cost is in
the per-keystroke work.

### L. No window hands its text to another process (property 7)

Only a device can show what the platform actually sent. A build rule fails any window opened without the
exclusion, but nothing offline sees the result.

Turn on the platform's logging, run the checks while watching `adb logcat`, then turn it off:

```bash
adb shell cmd autofill set log_level verbose
# … the checks below …
adb shell cmd autofill set log_level off
```

To read the result, focus a field and run `adb shell dumpsys autofill`; the verbose log names the fillable ids a
fill request carries. **Two answers pass:** `No sessions`, or a session whose structure has **no fillable id**.
Only a structure with an id in it fails. A session existing is not a failure: the toolkit reports that a field
was entered and the app cannot stop that, so check the structure's *contents*.

- [ ] Focus the **passphrase field** on the lock screen. No fillable id. If you type, type a throwaway string —
      never a real passphrase, which the keyboard would learn.
- [ ] Unlock, open the **search field**, type a character. No fillable id.
- [ ] Open the **new-album** dialog, then the **rename** dialog, typing in each. No fillable id — a dialog is
      its own window and does not inherit the host's exclusion.
- [ ] Open the **order menu** and the album's **overflow menu**. With one open,
      `adb shell dumpsys window windows` lists a second window for the app. Neither menu has a text field, so
      no fill request is made and no leak can show: record that the windows appear. The first menu that lists
      names will be measurable.
- [ ] Confirm the secure-window flag is **not** what does this: it is on throughout.
- [ ] Record the device and OS version beside the result. A pass on one version is not a pass on the next.

## Sign-off

As in [`README.md`](./README.md). Release-blocking: A, F, G and L.
