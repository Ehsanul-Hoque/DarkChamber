# 3 · AEAD, IVs/nonces & AAD

*Part of the [DarkChamber Knowledgebase](./README.md). Educational, not normative.*

Page 2 ended on AES-256-GCM. Using it means three terms: **AEAD**, the **nonce**, and **AAD**.
They are the moving parts of the [`.dchm` format](../FORMAT.md).

## AEAD: encryption that also detects tampering

**AEAD** = **A**uthenticated **E**ncryption with **A**ssociated **D**ata. It does two jobs at once:

1. **Encrypts** the plaintext (confidentiality).
2. **Authenticates** it — a 16-byte **tag** lets decryption check nothing was altered
   (integrity + authenticity).

- **Seal** takes `(key, nonce, plaintext, associated data)` and returns `ciphertext + tag`.
- **Open** takes `(key, nonce, ciphertext + tag, associated data)` and returns the plaintext
  **or fails** because the tag didn't verify.

There is no "decrypt but ignore the tag": a mismatch means *stop*. AES-256-GCM is an AEAD; so is
ChaCha20-Poly1305.

DarkChamber treats a failed tag as **possible tampering** and says so plainly — never retried, never
partly shown.

## The nonce (a.k.a. IV): use once, never repeat

A **nonce** ("number used once"; also called an **IV**, initialization vector) goes into the cipher
with the key, so encrypting the *same* plaintext twice gives *different* ciphertext.
For AES-GCM it is 12 bytes.

The nonce is **not secret**; it is stored in the clear next to the ciphertext. Its one rule is
absolute:

> [!WARNING]
> **Never reuse a (key, nonce) pair.** Under GCM, two messages sealed with the same key *and* nonce
> can leak plaintext and let an attacker forge valid tags. "Unique", not "secret", is what matters.

Two ways to keep nonces unique:

- **Random** — a fresh random nonce each time. Safe until you make so many that two collide by chance.
- **Counter** — start at 0, add 1 per message. Never repeats, as long as the counter is never reset
  under the same key.

DarkChamber combines them:

- Each object gets a fresh random 8-byte `nonce_prefix`.
- Each chunk appends its 4-byte counter. Prefix + counter = a unique 12-byte nonce per chunk.
- The header uses a reserved counter value that no chunk uses.
- Each object also has its own fresh key (DEK), so nonces never collide *across* objects.

The exact rules are in [`FORMAT.md`](../FORMAT.md) §2.3.

## AAD: bind context without encrypting it

**AAD** (the *associated data*) is extra bytes the tag covers but that are **not encrypted**.
If either the AAD or the ciphertext is altered, "open" fails.

Why authenticate something without encrypting it? To **bind a ciphertext to its context**. An
attacker can't move a validly encrypted piece to a place where the AAD no longer matches: the tag
check rejects it.

DarkChamber binds `file_id ‖ chunk_index ‖ is_last_flag` as the AAD of every chunk. That one choice
defeats a whole class of attacks with no extra crypto:

- **Reordering** chunks → the `chunk_index` no longer matches the position → tag fails.
- **Truncating** a file → the chunk marked `is_last` is missing → detected.
- **Splicing** in a chunk from another file → its `file_id` doesn't match → tag fails.

The 16-byte plaintext prelude is bound as the header's AAD the same way, so its magic, version and
nonce prefix can't be changed undetected.

## Putting the three together

One GCM chunk in DarkChamber:

```
seal( key = DEK,
      nonce = nonce_prefix ‖ chunk_counter,                # unique, never reused
      associated data = file_id ‖ chunk_index ‖ is_last,   # bound, not encrypted
      plaintext = this 1 MiB slice )
   → ciphertext ‖ 16-byte tag
```

That is the literal shape of a [`.dchm`](../FORMAT.md) chunk.

> [!NOTE]
> **Key takeaways**
> - **AEAD** encrypts *and* authenticates; "open" **fails** on a bad tag rather than return
>   corrupted data. AES-256-GCM is an AEAD.
> - A **nonce/IV** must be **unique per key — never reused** (catastrophic under GCM). It is public.
>   DarkChamber uses a random prefix + a per-chunk counter.
> - **AAD** is authenticated, unencrypted context. Binding `file_id ‖ chunk_index ‖ is_last`
>   defeats reordering, truncation and cross-file splicing for free.

Next → [Hashing](./04-hashing.md)
