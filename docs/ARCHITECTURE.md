# NovelVision: Architecture

## 1. The product in one line

A book becomes a vertical feed of short cards (60 to 120 words). Each scene (about 1,000 words) gets one AI picture, shown with a slow zoom and pan. Built for adults used to short-video apps who find plain-text books too much effort.

## 2. Hard rules

- **Book text never leaves the phone.** Parsing, card building, scene planning and scene description all run on the device. The picture service receives only a short prompt.
- **Prompts never name characters and never copy the book.** `PromptBuilder` uses looks text, not names. `VerbatimGuard` drops any field that shares 6 or more words in a row with the scene text, and refuses the whole prompt if it still does.
- **Pictures are private to the user.** No shared cache across users for uploaded books (copyright: sharing would be distribution of a derivative). Reuse is only inside one book on one phone.
- **Only DRM-free files.** DRM is detected (`META-INF/encryption.xml` with anything other than font obfuscation, or `rights.xml`) and refused with a clear message.
- **No backup.** `allowBackup=false` and data extraction rules exclude everything.
- **Every paid call goes through `IllustrationScheduler.decide`** (API key, Wi-Fi rule, per-book cap, daily cap, look-ahead, max 3 tries).
- **Nobody pays twice for one picture.** `SceneImageDao.claim` runs find / reuse / claim in one transaction; only PENDING or FAILED rows can be claimed; only GENERATING rows can be finished.

## 3. Modules

```
core/   plain Kotlin, no Android. All logic, all unit tests.
  parser/    TxtParser, EpubParser, BookImporter, Paragraphs (giant paragraph split, scene breaks)
  cards/     CardBuilder: paragraphs -> swipe cards
  scenes/    ScenePlanner: cards -> scenes (one picture each)
  extract/   CharacterIndex (cast + looks), RuleBasedSceneExtractor (place, light, weather, mood, people, things)
  prompt/    PromptBuilder, VerbatimGuard, ImageStyle
  spend/     IllustrationScheduler (the money gate)
  image/     ImageGenerator interface, FalImageGenerator (FLUX.2 pro), FalPricing
  catalog/   GutendexCatalog (public domain books)
  pace/      ReadingPace (autoplay time, minutes left)
  pipeline/  PreparedBook (everything derived from one book), IllustrationService (one scene -> one picture)

app/    Android: Compose UI, Room, WorkManager, DataStore, Coil
  data/      Room DB, BookRepository, BookFiles, SettingsRepository, RoomIllustrationStore
  work/      IllustrationWorker + IllustrationQueue
  ui/        library, discover (free classics), reader (Story Cards), characters, settings
```

One Android module is enough for now. Split only when build time hurts.

## 4. Data flow

1. **Import**: bytes -> `BookImporter` -> `Book` (chapters, paragraphs). The original file is copied to `filesDir/books/<sha256>.<ext>`. Only metadata goes into Room.
2. **Prepare**: `PreparedBook.from(book)` builds cards, scenes and the cast. It is deterministic, so card indexes are stable reading positions and scene indexes are stable cache keys. It is rebuilt from the file on each app start (fast) and kept in a small in-memory cache.
3. **Read**: `VerticalPager`, one card per page. The picture area has a fixed share of the screen, so text never jumps when a picture arrives. Position is saved when a swipe settles.
4. **Pictures**: entering a new scene enqueues `IllustrationWorker` (unique per book, `APPEND_OR_REPLACE`). The worker re-reads the position each round, asks the scheduler what to make, and calls `IllustrationService` per scene.
5. **Per scene**: describe scene on device -> build prompt (style + setting + time + weather + looks + objects + mood) -> claim the row -> call fal.ai with `sync_mode` -> write the JPEG atomically to `filesDir/images/<bookId>/` -> mark READY with its cost.

## 5. Cost model

- 576x1024 is 0.56 megapixel, inside fal's first-megapixel price ($0.03 for FLUX.2 pro, checked 2026-12-14).
- `ScenePlanner` defaults to 1,000 words per picture, plus a new picture at every chapter and explicit scene break. Alice in Wonderland (26,000 words, 12 chapters) gives 24 to 40 pictures.
- A 90,000-word novel is about 90 pictures, about $2.70 per reader at list price. Getting to $1 to $2 needs a cheaper model (FLUX.2 klein) or fewer pictures. Pictures per reader are not shared (copyright rule), except possibly for public domain books via a future server.

## 6. Known gaps

- Scene descriptions are keyword-based. They describe place, light and mood well, actions not at all. An on-device model can replace `RuleBasedSceneExtractor` behind `SceneExtractor`.
- Character faces are not locked. Looks text and a per-book seed help. Reference pictures (FLUX.2 edit endpoint, already supported by `FalImageGenerator`) would help more at about +50% cost.
- The fal.ai key lives on the phone. A launch needs a server that holds the key and meters usage.
- Room is at schema version 1 with exported schemas in `app/schemas`. After the first release every change needs a real migration. Never use destructive migration: the DB links paid pictures to scenes.
