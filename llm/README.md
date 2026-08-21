# `:llm`

Data/domain layer for the in-app LLM-powered "practice this card" chat feature. No UI code
lives here — see `com.ichi2.anki.llm` in `:AnkiDroid` for the Compose screens and Reviewer/
DeckPicker wiring.

## What belongs here

- The LLM provider abstraction (`provider/`) — request/response handling for OpenAI-compatible
  chat-completions endpoints.
- Prompt-template resolution and reference-vocabulary formatting (`PromptTemplates.kt`).
- Reading/writing exercise configs, per-note-type default exercises, review history, and known
  vocab through `Collection.config` (`data/AiConfigStore.kt`) — this data syncs with the
  collection via AnkiWeb like any other collection setting, so it is *not* a private local
  database.
- Device-local, non-synced state that must not travel inside the collection payload — the LLM
  API token and provider/endpoint choice (`data/AiSecrets.kt`, backed by
  `EncryptedSharedPreferences`).
- `CollectionAiAccess.kt` / `ReviewManager.kt` — reading notes/note types via
  `CollectionManager.withCol { }` and building the system prompt for a given note + exercise.

## What does not belong here

- Fragments, Compose screens, menu wiring — those live in `:AnkiDroid`.
- Anything that duplicates `:libanki` domain types instead of reusing them.

## Why this module exists

Keeps the AI feature's data/domain logic testable against `:libanki`'s in-memory test
collection (via `testFixtures`) without pulling in Android UI dependencies, mirroring how
`:anki-common` separates collection-facing logic from `:AnkiDroid`.
