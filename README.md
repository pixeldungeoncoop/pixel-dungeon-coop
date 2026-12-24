# Pixel Dungeon COOP

**Pixel Dungeon COOP** is a co-op version of [Shattered Pixel Dungeon](https://shatteredpixel.com/shatteredpd/), the
open-source traditional roguelike by Evan Debenham, which is based on
[Pixel Dungeon](https://github.com/00-Evan/pixel-dungeon-gradle) by [Watabou](https://watabou.itch.io/).
Two heroes explore the same randomly generated dungeon together online, each player on their own device.

> This is an unofficial fork. It is not made, supported or endorsed by the Shattered Pixel Dungeon developer.
> Please report problems with this version here, **not** to Shattered Pixel Dungeon.

Current version: **0.1.0**, based on Shattered Pixel Dungeon 4.0.3. Android is the main target; the desktop
version (Windows, macOS, Linux) works too and is used for testing.

Website: [pixeldungeoncoop.github.io](https://pixeldungeoncoop.github.io) · Download: the APK is attached to every
[release](https://github.com/pixeldungeoncoop/pixel-dungeon-coop/releases); F-Droid is planned.

## Features

- **Two heroes, one dungeon.** Both heroes share the floor, the gold and the alchemical energy; every hero keeps
  their own inventory. Enemies and rules are adjusted for two players.
- **Knocked down, not dead.** A hero who falls is knocked down first and can be revived by the partner.
- **Play together with Bot.** Nobody around? A bot plays the second hero, without any connection. It
  stays near you, fights at your side, helps you up and comes where you point.
  It rolls a die for every item: half of the loot is yours.
- **Co-op only.** With another person, every player plays their hero on their own device over the internet. There
  is no solo play and no play of both heroes on one device; the first start goes straight to the main menu (no tutorial run). All six heroes are
  available from the first game on.
- **Online without an account.** The host shares an invite (a small file or a line of text, e.g. through a
  messenger); whoever has the invite can join.
- **Saves.** An autosave for every run plus 20 manual save slots with optional titles. All saves can be exported to a file and imported on
  another device (*Settings* → data tab → *Transfer saves*).
- Everything else from Shattered Pixel Dungeon: six heroes with subclasses and talents, hundreds of items,
  five regions with 26 floors, bosses, challenges and badges.

## Online play, network and privacy

The devices connect directly where possible (local network, IPv6, UDP hole punching). If that doesn't work, the
game packets are relayed through **public MQTT brokers** (by default `broker.hivemq.com`, `broker.emqx.io` and
`test.mosquitto.org`, over TLS). The list can be changed in the game (*Settings* → data tab → *Relay servers*); the joining
player automatically also uses the brokers of the host.

- All game traffic is **encrypted end to end** (ECDH key exchange per session, AES-GCM). Only the two holders of
  the invite can read or inject packets; the relay brokers only see encrypted data, IP addresses and data volume.
- To find its public address the game asks public **STUN** servers (Google, Cloudflare). If a broker's name can't
  be resolved, it falls back to **DNS over HTTPS** (Cloudflare, Google).
- These third-party services are why the app carries F-Droid's *NonFreeNet* anti-feature. The game needs a network
  connection to be played.

Details: [docs/networking.md](docs/networking.md).

## Building

Requirements: JDK 21, and for Android the Android SDK (path in `local.properties`, `sdk.dir=...`).

```sh
./gradlew desktop:debug                # run the desktop version
./gradlew android:assembleDebug        # debug APK (package com.ceddie.pixeldungeoncoop.indev)
./gradlew android:assembleRelease      # unsigned release APK
./gradlew SPD-classes:test core:test   # unit tests (one test talks to the public MQTT brokers)
```

Release builds use R8 and need about 2 GB of free memory. On small machines, limit Gradle, e.g.
`./gradlew --no-daemon --max-workers=1 -Dorg.gradle.jvmargs="-Xmx1g -XX:MaxMetaspaceSize=384m" android:assembleRelease`.

Two desktop instances can play against each other for testing, driven by a small debug interface:
see [tools/coop-test/README.md](tools/coop-test/README.md).

The F-Droid build recipe and the release steps are in [tools/fdroid](tools/fdroid/README.md); the store texts and
images are in [metadata](metadata).

## Documentation

- [docs/coop-design.md](docs/coop-design.md) – game rules for two heroes, all design decisions, code map
- [docs/networking.md](docs/networking.md) – online play: state sync, transport, connecting, encryption
- [docs/balancing.md](docs/balancing.md) – all balance values and the balance log

Shattered Pixel Dungeon's own guides for working with the code also apply:
[Getting Started](docs/getting-started.md), [Compiling for Android](docs/compiling-for-android.md),
[Compiling for Desktop](docs/compiling-for-desktop.md), [Recommended changes for your own version](docs/recommended-changes.md).

## How this fork was made

This fork was developed with the help of an AI coding assistant (Claude by Anthropic). Shattered Pixel Dungeon
itself is made without generative AI, and its developer has asked not to be contacted about AI-assisted versions,
so please direct all questions about this fork here.

## Credits and license

- **Pixel Dungeon** by Watabou (Oleg Dolya), **Shattered Pixel Dungeon** by Evan Debenham, with art by
  Aleksandar Komitov, PumpkinVolt and Alastair Braun, music by Lumine Haaristo and Cube Code, sound effects by
  Celesti and the freesound.org authors listed in the game (*About*), and translations by Shattered's community
  translators on Transifex.
- Built with [libGDX](https://libgdx.com/).
- Co-op version by ceddie.

Pixel Dungeon COOP is free software under the **GNU General Public License v3 or later**, like the games it is
based on; see [LICENSE.txt](LICENSE.txt). If you like the original game, please consider supporting
[Shattered Pixel Dungeon](https://shatteredpixel.com/shatteredpd/).
