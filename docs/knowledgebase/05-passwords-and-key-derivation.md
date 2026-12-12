# 5 · Passwords & key derivation

*Part of the [DarkChamber Knowledgebase](./README.md). Educational, not normative.*

Pages 2–3 used a fully random 32-byte key. But people type *passphrases*, not random bytes.
This page bridges that gap — and explains why the tools here are deliberately **slow**.

## Why a passphrase isn't a key

A random 256-bit key has 2²⁵⁶ possibilities — unguessable. A passphrase has far less real
randomness ("entropy"): people reuse words, patterns and substitutions. Using its bytes as the key
would make the key easy to guess. Instead, a **key-derivation function (KDF)** converts it into a key
in a way that is expensive to attack.

## Why plain hashing (page 4) is the wrong tool

"Hash the password and use the digest as the key" has two problems:

1. **Hashes are fast, and that helps the attacker.** A GPU tries *billions* of guesses per second
   against a fast hash like SHA-256.
2. **Identical passwords hash identically.** An attacker can hash common passwords once and look
   everyone up in the table ("rainbow tables"), and can see who shares a password.

Password hashing fixes both with **salts** and **deliberate slowness**.

## Salt (and a word on pepper)

A **salt** is a random value made per password and stored *next to* the result. It isn't secret.
It is mixed in, so the same password gives a *different* output each time. This:

- defeats precomputation — a table would have to be rebuilt for every salt;
- hides that two users chose the same password.

A **pepper** is a secret value kept *apart* from the database (e.g. in code or a hardware module)
and mixed in too, so a stolen database alone isn't enough. Optional; it complements a salt.

## Make it slow on purpose: work factors

A password KDF is tuned to cost real work — say **~100–250 ms** per attempt. Unlocking once, you
don't notice. An attacker making billions of guesses pays that cost on every one. The knobs are
**work factors**: iterations, memory, parallelism. As hardware gets faster, you raise them.

## The password/KDF functions you'll meet

| Function     | Idea                                      | Notes                                                                |
|--------------|-------------------------------------------|----------------------------------------------------------------------|
| **PBKDF2**   | Hash the password many thousands of times | Old, common. Only *CPU*-hard: custom chips crack it well.            |
| **bcrypt**   | Purpose-built slow password hash          | Long-serving; uses little memory.                                    |
| **scrypt**   | Deliberately **memory**-hard              | Attackers must spend RAM, not just CPU — blunts GPU/ASIC farms.      |
| **Argon2id** | Modern, memory-hard, tunable              | Today's default. Argon2 won the Password Hashing Competition (2015). |

**Memory-hardness** is the modern key. Cracking hardware has plenty of compute but little fast
memory, so a function that demands memory levels the field.

## How DarkChamber uses this

- The key derived from your passphrase *wraps* (encrypts) the vault's master key. It never encrypts
  your files directly (page 7).
- A random **salt** is stored with the wrap. Changing your passphrase re-derives and re-wraps;
  your data is never re-encrypted.
- New vaults use **Argon2id**: 64 MiB of memory, 3 passes, 2 lanes. **PBKDF2-HMAC-SHA256** at
  600 000 iterations stays a supported fallback.
- The KDF and its parameters are stored *with each wrap*, so a vault wrapped with either one opens.

Exact parameters: [`FORMAT.md`](../FORMAT.md) §3.

> [!NOTE]
> **Key takeaways**
> - A passphrase isn't random enough to be a key — a **KDF** converts it into one.
> - **Plain fast hashes are wrong for passwords**: attackers try billions per second. Password KDFs
>   are **deliberately slow**.
> - A **salt** (random, per password, stored in the clear) defeats precomputation and hides shared
>   passwords; a **pepper** adds a secret kept elsewhere.
> - Prefer a **memory-hard** function: **Argon2id** (or scrypt). PBKDF2 is an acceptable fallback.
> - DarkChamber: **Argon2id** (64 MiB / 3 / 2) by default, PBKDF2-600k supported; the KDF and its
>   parameters travel with each wrap, so old vaults still open.

Next → [How DarkChamber uses all this](./06-how-darkchamber-uses-crypto.md)
