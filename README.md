<p align="center"><img src="docs/images/icon.svg" width="96" alt="Hatch icon"></p>
<h1 align="center">Hatch</h1>

Personal SSH client for Android: server list, full terminal, ed25519 keys behind
biometrics, host key verification, extra keys bar, snippets and SFTP.

Only the source code is distributed: there is no prebuilt APK. There are no screenshots here because
the app blocks them (`FLAG_SECURE`, see the security model).

## Build

Requires JDK 17 and the Android SDK (compileSdk 37).

```sh
export JAVA_HOME=~/development/jdk17
./gradlew assembleDebug                 # debug build
./gradlew assembleRelease               # signed release (see "Release signing")
adb install -r app/build/outputs/apk/release/app-release.apk
```

Dependencies are verified against `gradle/verification-metadata.xml`
(SHA-256 for everything, PGP signatures where the publisher signs, e.g. sshj and
BouncyCastle). After adding or updating a dependency, regenerate it and review the diff. Use an empty
Gradle home: with a warm cache Gradle can leave files out, and the build then fails on a fresh clone.

```sh
GRADLE_USER_HOME=$(mktemp -d) ./gradlew --write-verification-metadata pgp,sha256 --export-keys assembleDebug assembleRelease test assembleDebugAndroidTest
```

### Release signing

The release key is **not** in the repository. Gradle reads it from
`~/.gradle/gradle.properties`:

```
HATCH_RELEASE_STORE_FILE=/home/<you>/.android-keys/hatch-release.jks
HATCH_RELEASE_STORE_PASSWORD=...
HATCH_RELEASE_KEY_ALIAS=hatch
```

Back up the keystore and password: without them you cannot install updates over an
existing release install (you would have to uninstall, losing local data).

## Tests

```sh
./gradlew test :terminal:emulator:testDebugUnitTest       # JVM unit tests
./gradlew :core:security:connectedDebugAndroidTest         # Keystore tests on a device
```

Integration tests against a real SSH server (Docker):

```sh
docker compose -f docker/compose.yaml up -d
docker exec -i hatch-sshd sh -c 'mkdir -p /config/.ssh && cat >> /config/.ssh/authorized_keys' \
  < core/keys/src/test/resources/keys/ed25519.pub
HATCH_IT_HOST=127.0.0.1 HATCH_IT_KEY=$PWD/core/keys/src/test/resources/keys/ed25519 \
  ./gradlew :core:transport:test --rerun
```

To use the same server from the phone over USB: `adb reverse tcp:2222 tcp:2222`, then
connect to `hatch@127.0.0.1:2222` (password `hatch`). The container listens on
localhost only.

## Modules

| Module | What |
|---|---|
| `core:model` | Plain Kotlin models, address parser, host key policy, OpenSSH randomart |
| `core:keys` | Generate/import SSH keys (sshj + BouncyCastle) |
| `core:transport` | SSH connection, shell, SFTP (sshj). `TerminalChannel` is the seam for mosh later |
| `core:security` | Android Keystore vault, BiometricPrompt |
| `core:data` | Room: servers, known hosts, encrypted secrets, snippets |
| `core:ui` | Themes (palettes + terminal ANSI colors), bundled fonts, neon components |
| `terminal/*` | Termux terminal-emulator/view (Apache-2.0, modified, see `terminal/NOTICE`) |
| `feature/*` | Compose screens: servers, session, keys, sftp |
| `app` | Activity, navigation, foreground service |

## Look and feel

True black (`#000`) everywhere for AMOLED; color comes from thin outlines and text, and glow
marks only active state (live session, locked CTRL, cursor). Four themes, picked in
Settings: Phosphor (default), Ice, Synthwave, Amber CRT. Each theme also sets the terminal's
16 ANSI colors (tested for WCAG AA contrast on black) and, if enabled, the launcher icon via
one `activity-alias` per theme.

Fonts are bundled, never downloaded: JetBrains Mono NL (no ligatures, so one glyph per
terminal cell) and Space Grotesk, both SIL OFL; sources and hashes in `core/ui/NOTICE`.

The host key dialog shows the same randomart as `ssh-keygen -lv` (tested against real
`ssh-keygen` output) and the fingerprint in groups of four, so it can be compared with
`ssh-keygen -lvf /etc/ssh/ssh_host_ed25519_key.pub` on the server. The picture is a
comparison aid only: trust is still decided by the exact key match.

## Security model

What Hatch does:

- **Host keys**: an unknown key needs explicit confirmation of its SHA256 fingerprint;
  a changed key blocks the connection with no "connect anyway" button. Forgetting a key
  is a separate, confirmed action.
- **Algorithms**: sshj `SecurityProfile.DEFAULT` (no SHA-1 signatures, DSA, SHA-1 KEX or
  CBC), strict KEX (Terrapin mitigation), hybrid post-quantum KEX when available.
- **Private keys**: generated (ed25519) or imported on the device, then encrypted with
  AES-256-GCM using a per-key Android Keystore key (StrongBox when available) that
  requires a **strong biometric for every use**, is invalidated when a new biometric is
  enrolled and is unusable while the device is locked. The ciphertext is bound to its
  record (GCM AAD). Private keys cannot be exported; only the public key is shown.
  Weak keys (DSA, RSA < 2048) and FIDO keys are refused on import.
- **Passwords**: asked each time by default. Optionally saved with the same Keystore
  scheme, bound to server id + host + port + user: editing any of these makes the saved
  password undecryptable, so it is never sent to a different destination. A saved
  password rejected by the server is deleted.
- **No leaks**: no telemetry, no network besides SSH to your servers, no backups
  (`allowBackup=false`, data extraction rules exclude everything), no cleartext
  traffic, no logcat output (sshj has no SLF4J binding; Termux logger patched),
  `FLAG_SECURE` (no screenshots/recents thumbnails), the keyboard is told not to learn
  terminal input, copied terminal text is flagged sensitive, OSC 52 clipboard writes
  from servers are ignored.
- **Background**: a foreground service keeps sessions alive; its notification is hidden
  on the lock screen.

Known limits:

- Decrypted key objects and the password typed in the dialog live in app memory during
  login (Java/Compose strings and BouncyCastle keys cannot be reliably wiped). They are
  protected by the Android app sandbox.
- The Room database (server list, known hosts, snippets) is not encrypted; it holds no
  plaintext secrets. Do not put passwords in snippets.
- A debug build is debuggable: anyone with the unlocked phone and USB debugging can read
  app data. Use the release build day to day and keep USB debugging off.
- No independent security audit.

## License

[MIT](LICENSE), except for bundled third-party material, which keeps its own licence: the Termux
terminal emulator and view in `terminal/` (Apache-2.0, see `terminal/NOTICE`) and the fonts in
`core/ui` (SIL OFL, see `core/ui/NOTICE`).

The key pairs in `core/keys/src/test/resources/keys` are throwaway test fixtures. Never use them for
a real server.
