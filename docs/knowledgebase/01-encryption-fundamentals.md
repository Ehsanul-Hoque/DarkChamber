# 1 · Encryption fundamentals

*Part of the [DarkChamber Knowledgebase](./README.md). Educational, not normative.*

## The one-sentence idea

**Encryption turns readable data into scrambled data that only someone with the right key can turn
back.** Everything else is detail about doing that safely.

- **Plaintext** — the readable data (a photo, a note, a video).
- **Ciphertext** — the scrambled output. Without the key it should look like random noise.
- **Key** — a secret value. For us, a 256-bit random number (32 bytes).
  It separates "can read it" from "can't".
- **Encrypt** — plaintext + key → ciphertext. **Decrypt** — ciphertext + key → plaintext.

```
  plaintext ──(encrypt with key)──▶ ciphertext ──(decrypt with key)──▶ plaintext
```

## The key is the secret — not the method

**Kerckhoffs's principle**: a system should stay secure *even if everyone knows exactly how it
works*. Only the key is secret. A "secret algorithm" is a red flag: security that depends on nobody
looking is not security.

That is why DarkChamber publishes its whole design and the [`FORMAT.md`](../FORMAT.md) spec.
The strength lives entirely in the keys.

## Three different goals

People say "encryption" loosely, but security cares about three separate properties:

| Goal                | Question it answers             | Example failure                                                      |
|---------------------|---------------------------------|----------------------------------------------------------------------|
| **Confidentiality** | Can an attacker *read* it?      | Someone copies your vault file and views your photos.                |
| **Integrity**       | Has it been *changed*?          | Flipped bytes decrypt to garbage — or to *other* valid-looking data. |
| **Authenticity**    | Is it *from who/what I expect*? | A chunk from another file is swapped in, unnoticed.                  |

Plain scrambling buys only **confidentiality**. Integrity and authenticity need an *authenticated*
mode (pages 2 and 3). DarkChamber always uses authenticated encryption, so a tampered container is
*detected and rejected*, never silently shown.

## Two families of encryption

- **Symmetric** — the *same* key encrypts and decrypts. Fast; ideal for bulk data.
  AES (page 2) is symmetric.
- **Asymmetric** (public-key) — a *pair* of keys: a public one to encrypt, a private one to decrypt.
  Slower. Used to share a secret with someone you haven't met, and for signatures.

DarkChamber is local and single-user: nobody else needs to send it a secret. So its own crypto is
all symmetric.

## What is *not* encryption

None of these keep a secret:

- **Encoding** (Base64, hex, URL-encoding) — reformatting with no key. Anyone can undo it.
- **Compression** (zip, gzip) — makes data smaller. No key; anyone can undo it.
- **Hashing** (page 4) — a *one-way* fingerprint. You can't turn it back into the data.
  Good for integrity checks; useless for data you need to read back.

If there's no key, it isn't encryption.

## Where do keys come from?

A key is only as good as it is unpredictable. DarkChamber's keys come from two places:

- **Randomness** — a cryptographically secure random generator makes the real keys (32 random bytes).
- **Your passphrase** — not random enough to be a key itself. A deliberately slow
  **key-derivation function** (page 5) turns it into one.

> [!NOTE]
> **Key takeaways**
> - Encryption = plaintext + key → ciphertext, and back with the same (symmetric) key.
> - The **key** is the only secret; the method is public (Kerckhoffs). Distrust secret algorithms.
> - Three goals: **confidentiality** (unreadable), **integrity** (unchanged),
>   **authenticity** (from the expected source). Plain scrambling gives only the first.
> - Encoding, compression and hashing are **not** encryption — no key, no secret.

Next → [AES & block-cipher modes](./02-aes-and-block-cipher-modes.md)
