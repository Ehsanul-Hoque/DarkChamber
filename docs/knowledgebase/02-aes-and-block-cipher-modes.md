# 2 · AES & block-cipher modes

*Part of the [DarkChamber Knowledgebase](./README.md). Educational, not normative.*

Page 1 said encryption is "plaintext + key → ciphertext". Now: *which* cipher, and *how* to apply it.

## AES: the workhorse cipher

**AES** (Advanced Encryption Standard) is the symmetric cipher the world runs on: banks, HTTPS, disk
encryption, DarkChamber. It has been public and heavily attacked since 2001 and is still unbroken —
Kerckhoffs's principle (page 1) in action.

AES is a **block cipher**: it encrypts exactly **16 bytes (128 bits)** at a time. The key can be
128, 192 or **256 bits**. DarkChamber uses **AES-256**. A bigger key means more possible keys, so
brute force is even more infeasible.

> [!NOTE]
> "AES-256" names the **key size (256 bits)**, not the block size. The block is always 128 bits.

## The problem: files are bigger than one block

A block cipher only transforms 16 bytes. A photo is millions of bytes. So you need a rule for
applying the cipher across a long message: the **mode of operation**. A wrong mode destroys security
*even though AES itself is perfect*.

### ECB — the wrong way (never use it)

The naive mode: split the data into 16-byte blocks and encrypt each **independently**.

The fatal flaw: **identical plaintext blocks give identical ciphertext blocks**, so patterns survive.
The famous demo is the "ECB penguin": a bitmap of Tux encrypted with ECB still shows the penguin's
outline. Libraries ship ECB as a building block; that is not permission to pick it.

### CBC, CTR — chaining and counters

Better modes make each block depend on something that varies, so repeats no longer show:

- **CBC** (Cipher Block Chaining) — each block is mixed with the *previous* ciphertext block before
  encryption. Historically common; fiddly to use safely (padding, ordering).
- **CTR** (Counter) — encrypts a running counter to make a keystream, then XORs it with the
  plaintext. Streamable, and you can jump to any position (random access).

Neither gives **integrity**: alone, they can't tell you the ciphertext was tampered with.

### GCM — the mode DarkChamber uses

**GCM** (Galois/Counter Mode) is CTR *plus* a built-in authentication check:

- **Confidentiality** — a CTR keystream, so it streams and supports random access.
- **Integrity + authenticity** — a 16-byte **authentication tag** over the ciphertext. If even one
  bit changed, the tag doesn't match and decryption **fails** instead of returning corrupted data.

Encrypt-and-authenticate together is called **AEAD** (page 3). DarkChamber uses **AES-256-GCM** for
every encrypted object, because it is:

- **Streamable** — a multi-GB video never has to fit in memory.
- **Random-access** — jump straight to the chunk you need; that is how video **seeking** works.
- **Authenticated** — a tampered or corrupted vault file is refused, never shown.

GCM has one sharp edge: the **nonce** must never repeat under the same key. That is page 3.

> [!NOTE]
> **Key takeaways**
> - **AES** is a symmetric **block cipher** on 128-bit blocks; **AES-256** = 256-bit key.
> - A **mode of operation** applies the cipher across a long message. It matters as much as the cipher.
> - **ECB leaks patterns — never use it.** CBC and CTR hide patterns but give **no integrity**.
> - **GCM = CTR + an authentication tag**: confidentiality *and* integrity, streamable,
>   random-access. DarkChamber uses **AES-256-GCM**.

Next → [AEAD, IVs/nonces & AAD](./03-aead-iv-nonce-aad.md)
