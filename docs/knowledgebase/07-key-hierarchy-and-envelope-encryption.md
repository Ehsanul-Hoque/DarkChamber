# 7 · The key hierarchy & envelope encryption

*Part of the [DarkChamber Knowledgebase](./README.md). Educational, not normative — the binding spec
is [`FORMAT.md`](../FORMAT.md) §3.*

Page 6 sketched the layers of keys. This page answers the question that trips up most newcomers:
*if my files are encrypted with keys, what encrypts the keys?*

## Wrapping: encrypting a key with another key

"Wrapping" is just **encryption whose plaintext happens to be a key**. To wrap a 32-byte key `K`
under a wrapping key `W`, you AEAD-encrypt it like any other bytes (pages 2–3):

```
wrapped = AES-256-GCM(key = W, nonce = random, aad = context, data = K)   ‖ 16-byte tag
```

To *unwrap*, decrypt with `W`. If `W` is wrong — wrong passphrase, tampered bytes — the GCM tag fails
and you get an integrity error, not a silently wrong key. Everything below is just *which* keys wrap
*which*.

## Two levels: MasterKey and DEKs

- **MasterKey (MK)** — one random 256-bit key for the whole vault.
- **DEK** (data-encryption key) — one random 256-bit key **per object** (each file, note, thumbnail).

MK never touches file content. **MK wraps the DEKs**; each **DEK encrypts one object** as a `.dchm`
container (page 6). Why two levels, instead of encrypting everything under MK?

- **Delete = destroy one DEK.** Without its DEK, an object's ciphertext is permanent noise:
  instant, irreversible **crypto-shredding**, no overwriting needed.
- **Per-object isolation.** A mistake with one object's key never endangers another, and every object
  gets its own fresh nonces.

## Wrapping the MasterKey: the KeyStore and its slots

MK is never stored in the clear. It is kept **wrapped several independent ways**, so there is more
than one route in. Each route is a **slot**, and every slot holds *the same MK*:

```
KeyStore (the keys/mk.wrapped file)
 ├─ PASSPHRASE slot : wrapKey = KDF(your passphrase, salt)   → wrapped MK
 ├─ RECOVERY   slot : wrapKey = HKDF(your recovery key)      → wrapped MK
 └─ HARDWARE   slot : opaque platform blob                    (device-local)
```

Each of the two **KDF slots** (passphrase, recovery) stores:

- which KDF it used (`kdf_id`);
- that KDF's parameters (salt, iterations…);
- the GCM nonce;
- the wrapped MK bytes.

**Unlock** = pick a slot, derive its wrap key from your secret, unwrap MK into memory.
**Lock** = zeroize MK. MK lives only in RAM, never on disk unwrapped.

The **HARDWARE slot is different**: no secret you type, no KDF. The phone's secure hardware guards MK:

- **Android** wraps MK under an AES key that lives in the Android Keystore (StrongBox where present)
  and never leaves it.
- **iOS** keeps MK itself in a Keychain item; the stored blob is only a marker that finds it.

Either way, the slot is one **opaque platform blob**, not a `kdf_id` + parameters entry. It is
**device-local** (never in a backup). Each use needs a fresh **biometric** check (Face or fingerprint
unlock), bound to the key operation itself, not drawn in front of it. Re-enrolling biometrics
invalidates the slot, and you fall back to the passphrase. Details: [`ARCHITECTURE.md`](../ARCHITECTURE.md)
§3.1 and §8.

The hardware slot protects *our own MK wrap*. It is not an app lock ([ADR-002](../ADR/ADR-002-no-app-lock-feature.md)).

## What the indirection buys

- **Change passphrase** → re-derive and re-wrap *only the passphrase slot*. MK, the DEKs and every
  encrypted file are untouched.
- **Unlock** → any one slot unwraps MK into memory; MK unwraps each DEK when it is needed.
- **Delete one item** → destroy its DEK (crypto-shredding, above).
- **Panic wipe** → destroy the MK wraps; every DEK becomes unrecoverable at once.

## Why the slot's parameters are authenticated (AAD again)

Recall `aad = context` in the wrap above. DarkChamber sets it to the slot's own metadata —
`slot ‖ kdf_id ‖ kdf_params` — so those fields are **bound into the GCM tag** (AAD, page 3).

Say an attacker edits the stored iteration count down to `1`, or swaps in a weaker KDF, to make
cracking cheaper. The tag breaks, and the unwrap fails as tampering instead of using the weak
parameters. The cost knobs are stored in the clear, so they can be *raised* over time — but never
secretly *lowered*.

## Passphrase slot vs recovery slot: two different KDFs, on purpose

A passphrase has little entropy, so it must be stretched by a slow, memory-hard KDF (page 5).
The **recovery key** is 256 random bits — already full entropy. Stretching it slowly buys nothing.

| Slot       | Secret                | KDF                            | Why                                          |
|------------|-----------------------|--------------------------------|----------------------------------------------|
| PASSPHRASE | your typed passphrase | **Argon2id** (PBKDF2 fallback) | low entropy → must be **slow & memory-hard** |
| RECOVERY   | a random 256-bit key  | **HKDF-SHA256** (fast)         | full entropy → just needs clean *derivation* |

HKDF isn't a password stretcher. It derives one good key from another (here, a wrap key), with a
domain-separation label so the recovery wrap key can't collide with any other use.

## The recovery key: your way back on a new device

A **brand-new phone has no hardware slot**, and you might forget a passphrase. The **recovery key** is
the escape hatch: a random 256-bit key DarkChamber makes once and asks you to write down.

It is shown as grouped [Crockford base32](https://www.crockford.com/base32.html) with a checksum:

- the alphabet drops the look-alike letters `I L O U`;
- typing a look-alike still works (`I`/`L` read as `1`, `O` as `0`);
- a check character catches a typo *before* it wastes an unlock attempt.

The **raw bytes are what matter**; the text is just a form a person can copy by hand.

> [!NOTE]
> **Key takeaways**
> - **Wrapping** a key is AEAD-encrypting it under another key; unwrap fails loudly if the wrapping
>   key or the bytes are wrong.
> - One **MasterKey** wraps many **per-object DEKs**; destroying a DEK crypto-shreds one object.
> - MK is stored only **wrapped**, in **slots** (passphrase, recovery, hardware). Any one unlocks the
>   same MK; changing your passphrase re-wraps just that slot.
> - The KDF slots' **parameters are AAD-bound**: they can be raised, never secretly weakened.
> - The **passphrase** slot uses a slow memory-hard KDF; the full-entropy **recovery key** uses fast
>   HKDF and is shown as checksummed Crockford base32.
> - The **hardware** slot needs a biometric check on every use and never leaves the device.

← Back to the [Knowledgebase index](./README.md) · Normative spec: [`FORMAT.md`](../FORMAT.md) §3
