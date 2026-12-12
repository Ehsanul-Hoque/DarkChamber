# `.dchm` format test vectors

Committed, language-agnostic conformance vectors for the DarkChamber container
([`../FORMAT.md`](../FORMAT.md)). The `core:crypto` host tests run them on every commit. Other
decryptors can check themselves against the same files.

Layout:

- one subfolder per `cipher_id` — [`aes-256-gcm/`](./aes-256-gcm) is `cipher_id 0x01`;
- [`keystore/`](./keystore) — the KeyStore blob (`keys/mk.wrapped`, FORMAT.md §3.1) with its
  passphrase and recovery wraps, one case per passphrase KDF.

## Files

- `<cipher>/positive.json` — an array of cases. Each has fully specified inputs and the **expected
  container bytes**. A conforming implementation MUST:
  - encode the inputs to exactly `container`;
  - decode `container` back to `plaintext`.
- `<cipher>/negative.json` — an array of tampered or invalid cases, each made from a named positive
  by a small `mutation`. Decoding each MUST fail with the stated `expected_error`.

All byte fields are lowercase hex. Integer fields (`created_at`, `chunk_size`) are decimal.

### positive case schema
`name, version, cipher_id, dek, nonce_prefix, created_at, file_id, original_name, mime, chunk_size, plaintext, container`

### negative case schema
`name, from` (a positive `name`), `mutation`, `expected_error` (a `VaultError.Crypto` variant:
`IntegrityFailure` | `UnsupportedFormatVersion` | `MalformedContainer`).

Mutations: `set_byte@<offset>=<value>` (decimal), `flip_last_byte`, `truncate_one`, `append_zero`,
`swap_first_two_chunks`, `flip_first_header_byte`.

## Provenance (how the expected values were derived)

- The **cipher itself** is anchored to published constants, apart from our codec. A separate test
  checks that AES-256-GCM with an all-zero key and IV and empty input gives the NIST/McGrew tag
  `530f8afbc74536b9a963b4f1c4cb738b`, and that SHA-256("abc") matches its FIPS-180 answer.
- The **container bytes** come from the reference `DchmCodec`, with the framing fixed byte by byte
  by FORMAT.md §2. Together these lock the format against regressions and let an independent
  implementation reproduce it exactly. Why that is enough: FORMAT.md §7.
- Vectors use a small `chunk_size` (16) so the multi-chunk case stays compact; production uses 1 MiB.
