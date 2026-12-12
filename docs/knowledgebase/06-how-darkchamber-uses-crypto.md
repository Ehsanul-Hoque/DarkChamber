# 6 · How DarkChamber uses all this

*Part of the [DarkChamber Knowledgebase](./README.md). Educational, not normative — the binding spec
is [`FORMAT.md`](../FORMAT.md).*

Time to assemble pages 1–5 into the real system. Nothing new — just the pieces you've met, connected.

## The layers of keys

DarkChamber never encrypts your files with your passphrase. It uses a small hierarchy of keys:

```
  passphrase ─Argon2id─┐
  recovery key ─HKDF───┼─ each wraps ─▶ MasterKey (MK) ─ wraps ─▶ one DEK per object ─ encrypts ─▶ .dchm
  hardware keystore ───┘
```

- **MasterKey (MK)** — one random 256-bit key per vault. Stored only *wrapped* (encrypted), three
  independent ways.
- **DEK** (data-encryption key) — a separate random 256-bit key for *each* file, note or thumbnail.
  MK wraps every DEK; a DEK encrypts one object.

So a passphrase change re-wraps only MK, and deleting an item only destroys its DEK.
Page 7 explains the hierarchy in full.

## One object on disk: the `.dchm` container

Each object is encrypted under its DEK with everything from pages 2–4:

1. A **16-byte plaintext prelude** — magic `DCHM`, version, cipher id, header length, and the random
   `nonce_prefix` (page 3). Not encrypted, but **bound as the header's AAD**, so it can't be changed
   undetected.
2. An **encrypted header** — original name, MIME type, size, creation time, `sha256(plaintext)`
   (page 4) and chunk size — sealed with AES-256-GCM.
3. The content in **1 MiB chunks**, each sealed with **AES-256-GCM** (page 2) using:
   - a **unique nonce** — `nonce_prefix ‖ chunk counter` (page 3);
   - **AAD** = `file_id ‖ chunk_index ‖ is_last` (page 3: no reordering, truncation or splicing);
   - a **16-byte tag**, so any tampering makes "open" fail.

Byte layout: [`FORMAT.md`](../FORMAT.md) §2.

Each chunk is sealed on its own, so DarkChamber can:

- **stream** multi-GB files in bounded memory;
- **seek** in a video by decrypting only the chunk at the position you want.

A read that touches only some chunks checks each chunk's tag, but can't check the whole-file
`sha256`, which needs every byte. A whole-file read checks both. ([`FORMAT.md`](../FORMAT.md) §2.3
explains why the tags already decide against anyone without the DEK.)

## What each concept bought us

| Concept (page)          | Where it shows up                                                   |
|-------------------------|---------------------------------------------------------------------|
| Symmetric AES-256 (1–2) | Encrypting every object's content and header                        |
| GCM / AEAD + tag (2–3)  | Tamper-evident chunks; a corrupted vault file is refused, not shown |
| Unique nonce (3)        | `nonce_prefix ‖ counter`, fresh DEK per object — no reuse, ever     |
| AAD binding (3)         | `file_id ‖ chunk_index ‖ is_last` stops reorder, truncate, splice   |
| SHA-256 (4)             | Whole-file integrity digest in the header                           |
| Argon2id KDF + salt (5) | Turning your passphrase into the key that wraps the MasterKey       |

## Where it lives in the code

All of it is built, and the app uses it for every file it stores.

- **`core:crypto`** is the only module that touches cipher primitives. It holds:
  - the `CryptoEngine` seam over the cipher library;
  - the `.dchm` codec;
  - the key hierarchy and the KeyStore blob;
  - `VaultSession`, which holds MK in memory while unlocked and zeroizes it on lock;
  - the `SecureKeyStore` and `BiometricAuthenticator` seams for the hardware slot.
- Committed [format test vectors](../format-test-vectors) pin the container and KeyStore bytes.
- How the app composes it: [`ARCHITECTURE.md`](../ARCHITECTURE.md) §3 and §8.
- What it does and does **not** defend against: [`THREAT_MODEL.md`](../THREAT_MODEL.md).

> [!NOTE]
> **Key takeaways**
> - **Envelope encryption**: one random **MasterKey**, wrapped by passphrase, recovery key and
>   hardware keystore; MK wraps a **per-object DEK**; the DEK encrypts the object.
> - Each object is a **chunked AES-256-GCM `.dchm`** container using the nonce, AAD and hash ideas of
>   pages 2–4.
> - Independent chunks give streaming and seeking; per-chunk tags make every chunk tamper-evident.

Next → [The key hierarchy & envelope encryption, in detail](./07-key-hierarchy-and-envelope-encryption.md)

← Back to the [Knowledgebase index](./README.md) · Normative specs: [`FORMAT.md`](../FORMAT.md) ·
[`THREAT_MODEL.md`](../THREAT_MODEL.md)
