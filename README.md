# NovelVision

Android reader that turns a book into a feed of short swipe cards, with an AI picture for every scene.

## What works

- **Library**: add any DRM-free EPUB or TXT (file picker or "Open with"), or the bundled *Alice in Wonderland* sample.
- **Free classics**: search and download public domain books from Project Gutenberg (via Gutendex).
- **Story Cards reader**: one card of 60 to 120 words per swipe, a picture per scene with a slow zoom and pan, autoplay at your reading speed, read-aloud with the phone's voice, minutes left in chapter, reading position saved.
- **Pictures**: FLUX.2 [pro] on fal.ai at 576x1024 (about $0.03 each), about one per 1,000 words (about 90 per novel). Made a few scenes ahead of you, never for chapters you have not reached.
- **Spend control**: per-book and per-day limits, Wi-Fi only option, retries capped at 3, no double payment for one picture (atomic claim in Room).
- **Characters**: the app finds the cast and their looks; you can correct a look and later pictures follow it.
- **Privacy**: book text never leaves the phone. Only a short scene description (no names, no copied sentences) is sent. Cloud backup is off.

## Not done yet (needs a decision or a person)

- **API key on the phone.** For now you paste your own fal.ai key in Settings. A real launch needs a small server that holds the key, checks payment and forwards prompts. `ImageGenerator` is the seam to swap.
- **Picture quality is untested.** The prompts come from a rule-based scene reader. Nobody has judged real pictures yet.
- **Character consistency** relies on fixed looks text plus one seed per book. Reference images (FLUX.2 edit endpoint) are supported by the client but not used yet: they add about 50% to the cost per picture.
- **On-device language model** (Gemini Nano) for better scene descriptions: the `SceneExtractor` interface is ready, no implementation.
- Release signing, store listing, privacy policy page, copyright takedown page.

## Project layout

- `core/`: plain Kotlin, all the logic and its tests (parsers, cards, scene plan, cast finder, prompt builder and copy guard, spend gate, fal.ai client, Gutenberg client, reading pace, picture service). Builds anywhere Maven Central is reachable.
- `app/`: the Android app (Compose, Room, WorkManager, DataStore, Coil).
- `docs/ARCHITECTURE.md`: design and the rules that keep money and privacy safe.

## Build

```bash
./gradlew :core:test                 # logic tests, no Android SDK needed
./gradlew :core:test -PcoreOnly      # same, in a sandbox without Google's Maven repository
./gradlew :app:assembleDebug         # needs the Android SDK
```

GitHub Actions builds the app, runs all tests and lint on every push, and uploads the debug APK as an artifact (`novelvision-debug-apk`).

## Try it on a phone

1. Download the APK artifact from the latest green run under the repository's Actions tab and install it.
2. Get a key at fal.ai, paste it in Settings, and set a spending limit you are happy with.
3. Open the Alice sample and swipe.
