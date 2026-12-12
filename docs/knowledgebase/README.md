# DarkChamber Knowledgebase — security from zero

A from-scratch primer on the ideas DarkChamber is built on. If *AES*, *nonce*, *AEAD*, *hash* or
*key derivation* are new to you, start here. Afterwards you can read [`FORMAT.md`](../FORMAT.md) and
[`THREAT_MODEL.md`](../THREAT_MODEL.md) and see *why* the app is shaped the way it is.

## Who this is for

Contributors and curious users with no cryptography background. No math beyond counting.
The goal is a correct mental model, not a course. Each page ends with **key takeaways**.

> [!IMPORTANT]
> **This folder is educational, not normative.** When it simplifies, it says so. The sources of truth
> are [`FORMAT.md`](../FORMAT.md) (the `.dchm` container) and [`THREAT_MODEL.md`](../THREAT_MODEL.md)
> (what DarkChamber does and does not defend against). If a page here disagrees with them, they win —
> please open an issue.

## Learning path

Read in order; each page builds on the last.

1. [Encryption fundamentals](./01-encryption-fundamentals.md) — plaintext, ciphertext, keys, and the
   three goals: confidentiality, integrity, authenticity.
2. [AES & block-cipher modes](./02-aes-and-block-cipher-modes.md) — what AES is, and why the *mode*
   matters as much as the cipher.
3. [AEAD, IVs/nonces & AAD](./03-aead-iv-nonce-aad.md) — authenticated encryption, the number you must
   never reuse, and binding context to a ciphertext.
4. [Hashing](./04-hashing.md) — one-way fingerprints: what SHA-256 is for, and what it is not.
5. [Passwords & key derivation](./05-passwords-and-key-derivation.md) — turning a passphrase into a
   strong key, and why plain hashing is the wrong tool.
6. [How DarkChamber uses all this](./06-how-darkchamber-uses-crypto.md) — the concepts assembled into
   the real `.dchm` container.
7. [The key hierarchy & envelope encryption](./07-key-hierarchy-and-envelope-encryption.md) — wrapping
   keys with keys: MasterKey, per-object DEKs, the KeyStore slots, the recovery key.

## How to use it

Skim once for the shape. Then keep it open beside `FORMAT.md` when you work on `core:crypto`.
