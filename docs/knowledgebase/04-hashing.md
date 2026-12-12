# 4 · Hashing

*Part of the [DarkChamber Knowledgebase](./README.md). Educational, not normative.*

Page 1 warned that hashing is **not** encryption. So what *is* it, and why does DarkChamber use it?

## A hash is a one-way fingerprint

A **cryptographic hash function** takes any input — one byte or a 4 GB video — and gives a
fixed-size **digest** (for SHA-256, always 32 bytes). The same input always gives the same digest;
different inputs give wildly different digests.

```
  "hello"            ─▶ 2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824
  "hello."           ─▶ 1589999b...  (completely different — one added byte)
  a 4 GB movie file  ─▶ 32 bytes
```

"One-way" is the point: input → digest is easy; digest → input is **infeasible**.
A hash is a fingerprint, not a container — you can't get the data back out.

## What makes a hash "cryptographic"

1. **Deterministic** — same input, same digest, always. That is what lets you compare.
2. **Fast** — cheap over lots of data. *(For passwords, page 5, fast is exactly wrong.)*
3. **Preimage-resistant (one-way)** — given a digest, you can't find an input that produces it.
4. **Collision-resistant** — you can't find two *different* inputs with the *same* digest.
5. **Avalanche effect** — flip one input bit and about half the output bits flip.
   Similar inputs give unrelated digests.

Once a hash's collision resistance is broken, it is dead for security.

## The SHA family (and MD5)

| Function    | Digest size | Status                                         | Use it?                   |
|-------------|-------------|------------------------------------------------|---------------------------|
| **MD5**     | 128-bit     | **Broken** — collisions are trivial            | Never (for security)      |
| **SHA-1**   | 160-bit     | **Broken** — practical collisions shown (2017) | Never (for security)      |
| **SHA-256** | 256-bit     | Strong, current standard                       | Yes — DarkChamber uses it |
| **SHA-512** | 512-bit     | Strong (SHA-2 family, wider)                   | Fine                      |
| **SHA-3**   | 224–512-bit | Strong, different internal design              | Fine (a backup to SHA-2)  |

"SHA-2" is the family; **SHA-256** is its 256-bit member and today's default. **SHA-3** is a newer,
separate design, so the world doesn't rely on one construction. You will still see MD5 and SHA-1 as
plain checksums — never for anything a security decision depends on.

## What hashing is *for* — and what it is *not*

**Good uses:**

- **Integrity** — store a file's hash; recompute it later; matching digests mean the file is intact.
  DarkChamber keeps `sha256(plaintext)` in each object's header as a whole-file check, on top of the
  per-chunk GCM tags (page 3).
- **Fingerprinting** — a short stand-in for a big blob, e.g. to spot two identical files without
  comparing every byte.
- **Building block** — hashes drive signatures, HMACs and the password functions of page 5.

**Not for:**

- **Encryption** — a hash is one-way; there is nothing to decrypt. To get data back, encrypt it.
- **Storing passwords directly** — a plain, *fast* hash is weak against guessing. That needs a
  *deliberately slow* function: page 5.

> [!NOTE]
> **Key takeaways**
> - A hash is a **one-way, fixed-size fingerprint**; you can't recover the input from it.
> - Key properties: deterministic, one-way (preimage-resistant), collision-resistant, avalanche.
> - **MD5 and SHA-1 are broken.** Use **SHA-256** (or SHA-3). DarkChamber uses SHA-256.
> - Hashing is for **integrity and fingerprinting** — *not* encryption, *not* raw password storage.

Next → [Passwords & key derivation](./05-passwords-and-key-derivation.md)
