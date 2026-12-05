# Local Games Manager

> **Status / Priority:** Deferred (lower priority than
> `plans/tricks-online-plan.md` and `plans/server-game-plugins-plan.md`). Keep
> this plan aligned with the server plugin refactoring so `LocalGamesManager`
> and `GamesManager` share `ManagedGameRegistry` cleanly when local play /
> GotFive persistence is prioritized.

Bring the server-side `GamesManager` registry pattern to the client so that
local (offline / pass-and-play) games can be created and listed without a server
or user login. Persistence is deferred to a separate implementation phase.

## Motivation

- `GamesManager` is already 90 % portable: its `Map<String, ManagedGame>` +
  `runningGames: Flow` core has zero server dependencies.
- GotFive and local Tricks (`TricksMultiPlayerScreen`) run entirely in-process
  today and have no persistence.
- Contacts could be played locally (pass-and-play) using the existing
  `ContactsGameFacadeImpl` with no network at all.
- No Firebase auth or user registry is needed for local play — players are
  identified by locally-generated UUIDs stored in `Settings`.

---

## Shared types: move `GameMetadata` and `ManagedGame` to `core`

Currently in `server/.../GamesManager.kt`. They have no server dependencies.

**Files to change**

| Action | File |
|--------|------|
| Create | `core/src/commonMain/kotlin/cz/kotu/gamearena/model/ManagedGame.kt` |
| Update | `server/.../GamesManager.kt` — replace local definitions with imports |

**New file content**

```kotlin
// core/src/commonMain/kotlin/cz/kotu/gamearena/model/ManagedGame.kt
package cz.kotu.gamearena.model

import cz.kotu.gamearena.model.RunningGameStatus
import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

data class GameMetadata(
    val id: String,
    val type: String,
    val playerUids: List<String>,  // local: opaque UUIDs; server: Firebase UIDs
    val createdAt: Instant,
)

interface ManagedGame {
    val metadata: GameMetadata
    val status: Flow<RunningGameStatus>
    val playerIdsByUid: Map<String, String>
        get() = emptyMap()
}
```

> `RunningGameStatus` is already in `core` (`GamesNetworkProtocol.kt`) — no
> additional move needed.

---

## Shared registry and persistence repository

Share behavior without sharing a Room entity or database implementation:

- `core/commonMain` owns `ManagedGame`, `GameMetadata`, and a reusable
  `ManagedGameRegistry`.
- `ManagedGameRegistry` owns the ID map, mutex/collision rules, registration,
  lookup, running-game flow, and generic repository-backed save/restore hooks.
- `server/GamesManager` and `app/shared/LocalGamesManager` compose the shared
  registry while keeping game-specific creation, persistence serialization, and
  lifecycle out of the registry itself.
- Do not place Room, Android, JVM, iOS, or browser database dependencies in
  `core`.

Persistence is behind a platform-neutral interface:

```kotlin
data class PersistedGame(
    val id: String,
    val type: String,
    val playersJson: String,
    val createdAtMillis: Long,
    val stateJson: String,
    val logsJson: String,
    val updatedAtMillis: Long,
)

interface GameRepository {
    suspend fun upsert(game: PersistedGame)
    suspend fun list(): List<PersistedGame>
    suspend fun findById(id: String): PersistedGame?
}
```

This interface can live in `core` and be implemented for server storage.
`RoomGameRepository` in `server` adapts the existing `StoredGame` Room entity
and `GameDao`; no second client Room database or copied migration is needed.

For an initial client implementation, `GameRepository` can be a no-op/in-memory
repository or omitted from `LocalGamesManager`. The same registry API remains
available for a later platform adapter without restructuring manager code.

## Per-game strategies / plugins and server-only extensions

Because `GamesManager` now handles multiple game types (`"contacts"`, `"tricks"`,
with more planned), server game implementations should be extracted into
per-game `ServerGamePlugin` strategies (see `plans/server-game-plugins-plan.md`)
rather than accumulating per-game `create*` methods and `when (record.type)`
branches on `GamesManager`:

- **Server (`ServerGamePlugin`):** Each game type (`ContactsServerPlugin`,
  `TricksServerPlugin`, future games) owns its own server creation, config
  decoding, `PersistedGame` serialization/restoration, HTTP/SSE routes, and
  optional server-only extensions (such as Contacts' `PushNotificationService`
  observer and `ContactsAiStart` runner lifecycle). `GamesManager` does not
  depend on `PushNotificationService`, `ContactsAiStart`, or concrete game
  classes.
- **Client (`LocalGamesManager`):** Composes `ManagedGameRegistry` and can
  likewise delegate to per-game local factories or `LocalGamePlugin` entries for
  `"gotfive"`, local `"contacts"`, and local `"tricks"` without `UserDao`,
  `PushNotificationService`, or server AI runners.
- Keep `ServerGamePlugin` (server) and local game factories/plugins (`app/shared`)
  distinct so `core` stays free of Ktor routes, Firebase UIDs, AI, and Compose
  UI types.

---

## `LocalGamesManager` in `app/shared`

A slimmed-down port of `GamesManager` with no `userDao`, no
`notificationService`, and no AI.

**File:** `app/shared/src/commonMain/kotlin/cz/kotu/gamearena/LocalGamesManager.kt`

```kotlin
class LocalGamesManager(
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Instant = Clock.System::now,
    private val registry: ManagedGameRegistry = ManagedGameRegistry(),
    private val gameRepository: GameRepository? = null,
) {
    val runningGames: Flow<List<LocalGameSummary>> =
        registry.runningGames.map { games -> games.map { it.toLocalGameSummary() } }

    // Per-game-type factory methods:
    suspend fun createGotFiveGame(players: List<LocalPlayer>): GotFiveManagedGame
    suspend fun createLocalContactsGame(players: List<LocalPlayer>, config: ContactsGameConfig): ContactsGame
    // Tricks when ready

    fun game(id: String): ManagedGame? = registry.game(id)

    // For tests / future game types:
    suspend fun register(game: ManagedGame)
}
```

### `LocalPlayer`

No Firebase UID. Players for local games are identified by a client-generated
UUID stored in `Settings`, with a display name also from `Settings`.

```kotlin
data class LocalPlayer(val id: String, val displayName: String)
```

`ContactsPlayer.uid` will be set to this local UUID. The server never sees it.

### `LocalGameSummary`

A client-local summary must remain distinct from the server `RunningGame`
contract. It should contain the local game ID, stable type, opaque local player
IDs/display names, creation time, and optional status.

Do not encode local players as server Firebase UIDs or make `RunningGame`
optional-UID just to merge lists. Keep local and remote entries in separate
states or represent the UI union explicitly:

```kotlin
sealed interface GameListEntry
data class LocalGameEntry(val game: LocalGameSummary) : GameListEntry
data class RemoteGameEntry(val game: RunningGame) : GameListEntry
```

This keeps authenticated server identity and local pass-and-play identity
separate through display and navigation.

---

## Persistence decorator

Keep persistence behind `GameRepository`; neither the shared registry nor a game
facade should import Room.

The existing `PersistingContactsGameFacade` can remain server-side, but call
through `GameRepository` instead of `StoredGame`/`GameDao` directly. A later
client repository implementation can use browser or platform storage through
the same interface.

The initial local manager does not need persistence. It may accept
`gameRepository: GameRepository? = null`, matching the existing server pattern,
and skip restore/upsert when it is absent.

---

## `@Serializable` on `GotFive.GameState`

`GameState` is a plain data class tree in `core/commonMain`. Adding
`@Serializable` enables `stateJson` persistence.

**File:** `core/src/commonMain/kotlin/cz/kotu/game/gotfive/model/GameState.kt`

Changes:
- Annotate `GameState`, `Phase` subclasses, and `Tile` with `@Serializable`.
- Remove or replace `private constructor` if it prevents kotlinx.serialization
  from constructing `GameState` on common targets. Keep `create()` as the
  production initial-state factory.
- `Color` is an enum and can use generated enum serialization.
- `Tiles.all` is a singleton — no serialization needed.

Add deterministic round-trip tests for:

- `PickFromPool`
- `PickFromOffer`
- `ChooseHint(tile)`
- a state containing non-empty pool, offer, notes, and dot hints

These serializable states can be persisted later under a `"gotfive"` game-type
discriminator. Do not add a client database in this phase.

---

## Wire into `AppComponent` / `GamesViewModel`

- Add `LocalGamesManager` as an `@AppScope` provider in `AppComponent`.
- `GamesViewModel` currently only talks to `GamesClient` (server games). After
  this change it will also hold a reference to `LocalGamesManager` and merge
  local + remote game lists for display — or a separate `LocalGamesViewModel`
  handles only local games, depending on UX.

---

## Implementation steps

```mermaid
flowchart TD
    A["Step 1 — Move GameMetadata + ManagedGame to core"] --> B
    B["Step 2 — Extract ManagedGameRegistry"] --> C
    C["Step 3 — Add GameRepository contract"] --> D
    D["Step 4 — Adapt GamesManager + ServerGamePlugins"] --> E
    E["Step 5 — Verify plugin-isolated extensions"] --> F
    F["Step 6 — @Serializable on GotFive GameState"] --> G
    G["Step 7 — Build LocalGamesManager\nfrom shared registry"] --> H
    H["Step 8 — Wire AppComponent"] --> I
    I["Step 9 — GotFive, Contacts, and Tricks local entry points"]
```

### Step 1 — Move `GameMetadata` + `ManagedGame` to `core`

- Create `core/.../model/ManagedGame.kt` with the two types.
- Delete local definitions from `GamesManager.kt`, add import.
- Verify: `:core:jvmTest`, `:server:test`.

### Step 2 — Extract `ManagedGameRegistry`

- Create a reusable registry in `core/commonMain` for registration, lookup,
  collision checking, and running-game flows.
- Keep game-specific creation and activation in `ServerGamePlugin`
  implementations (server) and `app/shared/LocalGamesManager` (client).
- Adapt `GamesManager` to use the registry instead of its private map/flow.
- Verify: `:core:jvmTest`, `:server:test`, `:app:shared:compileKotlinJvm`.

### Step 3 — Add `GameRepository`

- Add `PersistedGame` and `GameRepository` to `core/commonMain`.
- Implement `RoomGameRepository` in `server` around existing `StoredGame` and
  `GameDao`.
- Change server persistence calls to use `GameRepository`; retain the existing
  Room entity, schema, and migrations unchanged.
- Verify: `:server:test`.

### Step 4 — Adapt server `GamesManager` and `ServerGamePlugin`s

- Make server game creation and restore use `ManagedGameRegistry` and
  `GameRepository` (if `plans/server-game-plugins-plan.md` is already completed,
  only `GamesManager` and `ServerGameContext` need updating rather than each
  game type).
- Keep server-only user lookup in `GamesManager` / server plugins.
- Verify: `:server:test`.

### Step 5 — Ensure server-only extensions remain isolated in plugins

- Verify push notification observation/delivery and AI runner lifecycle live in
  `ContactsServerPlugin` (per `plans/server-game-plugins-plan.md`) rather than
  `GamesManager` or `ManagedGameRegistry`; local Contacts games do not install
  them.
- Verify: `:server:test`.

### Step 6 — `@Serializable` on `GotFive.GameState`

- Annotate `GameState` and its inner `Phase` sealed class, `Tile`, `Color`.
- Verify: `:core:jvmTest`.

### Step 7 — Build `LocalGamesManager`

- Create `LocalGamesManager.kt` in `app/shared/commonMain`.
- Compose the shared `ManagedGameRegistry`.
- Implement game-specific creation (or local game plugins) for `"gotfive"`,
  `"contacts"`, and `"tricks"`.
- Accept `gameRepository: GameRepository? = null`; when null, operate in memory.
- No `userDao`, notifications, or AI.
- Verify: `:app:shared:compileKotlinJvm`.

### Step 8 — Wire `AppComponent`

- Add `@Provides @AppScope fun provideLocalGamesManager(...): LocalGamesManager`.
- Verify: `:app:shared:compileKotlinJvm`.

### Step 9 — GotFive and local Contacts entry points

- Implement `createGotFiveGame()` in `LocalGamesManager`.
- `GotFiveManagedGame` owns a `MutableStateFlow<GameState>` and exposes a read-
  only `StateFlow<GameState>` to the UI.
- Every GotFive mutation goes through one typed wrapper method that updates the
  state flow.
- `ManagedGame.status` derives from the state flow and can remain
  `RunningGameStatus.Unknown` or add a GotFive-specific status after there is a
  stable network/UI status contract.
- `createLocalContactsGame(players: List<LocalPlayer>, config)` — no UID
  lookup, players supplied directly as `ContactsPlayer(id, displayName)`.
- Local player UUID generated/stored in `Settings` on first launch.
- Contacts UI needs a local-game entry point that skips the server lobby.

---

## What is explicitly out of scope

| Concern | Why excluded |
|---------|-------------|
| Server `UserDao` / Firebase UID resolution | Not needed for local games |
| `PushNotificationService` | Server push infra |
| AI runners (`ContactsAiStart`) | Gemini API, server-only for now |
| Client `GameRepository` implementations | Add later only when a storage target is chosen |
| Syncing local games to server | Future feature |
| Multi-device local game sharing | Future feature |
