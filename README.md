# همسة (Hamsa)

A tiny Android overlay that lets you type a normal message over any chat app and puts a sealed
version of it into the chat's own input box. Only someone holding the same key can read it.

- **No internet permission at all.** Not `INTERNET`, not `ACCESS_NETWORK_STATE`. The app cannot
  reach anything, so the accessibility permission it uses can only do the local job it describes.
- **Standard crypto only:** AES-256-GCM, a fresh random 96-bit nonce per message, key derived with
  PBKDF2-HMAC-SHA256 (210,000 rounds). No invented cipher.
- **Chat-safe output:** the sealed text is base64url without padding, so it survives being pasted
  into any messenger.
- **Free, open source, GPL-3.0.** No accounts, no telemetry, no server, no ads.

## How it works

1. Paste your key once in the app (the same key string lives on the other side).
2. Turn on "appear over other apps" and the accessibility service.
3. Tap the floating bubble over any chat. Write normally in the panel; press **شفر**. The sealed
   text is placed in the chat's input box, and you press send in the chat as usual.
4. To read: paste a sealed message into the panel and press **فك** (or use "خد اللي في الخانة" to
   pull it straight out of the chat's input box).

## Wire format

```
base64url( 0x01 || nonce[12] || AES-256-GCM ciphertext || tag[16] )
key = PBKDF2-HMAC-SHA256(password = key string, salt = "hamsa-v1-key-salt",
                         iterations = 210000, dkLen = 32)
```

## Build

Built with the Android SDK tools directly (aapt2, javac, d8, apksigner). See `build.sh`.

## Test

`ci/emulator_test.py` runs on a real Android emulator in GitHub Actions and proves, with
screenshots, that the overlay appears over another app, that the sealed text lands in that app's
input box, and that pasting sealed text back shows the real words.

## License

GPL-3.0. See `LICENSE`.
