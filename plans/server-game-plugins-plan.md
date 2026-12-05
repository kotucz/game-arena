# Server Game Plugins Plan

Extract per-game server implementations (`"contacts"`, `"tricks"`, and future
game types) out of `GamesManager` and `GameRoutes` using a Strategy / Plugin
pattern, while keeping per-game facades and routes strongly typed and aligned
with `plans/local-games-manager.md`.

## Sequencing

1. **First — finish `plans/tricks-online-plan.md` (Phases 2–5).**
   Complete Tricks persistence/restore, routes, lobby/UI integration, and
   end-to-end verification before refactoring into plugins. Having both Contacts
   and Tricks working end-to-end provides two concrete vertical slices across
   creation, persistence, SSE/action routes, and error mapping.
2. **Next — execute this plan.**
   Extract `ServerGamePlugin` strategies and make `GamesManager` and
   `POST /api/games` game-type agnostic.
3. **Later (deferred / lower priority) — execute `plans/local-games-manager.md`.**
   Move `GameMetadata`, `ManagedGame`, `ManagedGameRegistry`, and
   `GameRepository` into `core` and introduce `LocalGamesManager` for offline /
   pass-and-play games (`GotFive`, local `Contacts`, local `Tricks`).

---

## Problem in current code

`server/src/main/kotlin/cz/kotu/gamearena/GamesManager.kt` currently mixes
cross-game registry concerns with concrete game implementations:

- **Cross-game registry & infra:** `games` map, `gamesMutex`, `runningGames`
  flow, `idGenerator`, `playerIdGenerator`, `clock`, `register`, `game(id)`,
  `userDao`, `gameDao`.
- **Contacts-specific logic:** `createContactsGame` /
  `createContactsGameInternal`, `contactsGame(id)`, `ContactsGame`,
  `ManagedContactsPlayer`, `PersistingContactsGameFacade`, the `"contacts"`
  branch in `restorePersistedGames()`, `observeGameNotifications()` +
  `notificationRecipientUids()` (`PushNotificationService`), and
  `startAiPlayers()` (`ContactsAiStart`).
- **Tricks-specific logic:** `createTricksGame` / `createTricksGameInternal`,
  `tricksGame(id)`, player count constants, and (once online Tricks Phase 2
  finishes) Tricks persistence/restore.
- **Route coupling in `routes/GameRoutes.kt`:** `POST /api/games` branches on
  `request.type` and decodes game-specific config DTOs inline; game-specific
  routes are mounted inline inside `gameRoutes(...)`.

Adding more game types directly into `GamesManager` and `GameRoutes` does not
scale: every new game adds constructor dependencies (AI, notifications, config
decoders), `when (record.type)` branches, and creation/lookup methods to a
single class.

---

## Target design

### 1. `ServerGamePlugin` strategy interface

Each game type implements a `ServerGamePlugin` (keyed by its stable `type`
discriminator, e.g. `"contacts"`, `"tricks"`):

```kotlin
interface ServerGamePlugin {
    val type: String

    suspend fun create(
        players: List<User>,
        configJson: String,
        context: ServerGameContext,
    ): ManagedGame

    suspend fun restore(
        record: StoredGame, // or PersistedGame once GameRepository is in core
        context: ServerGameContext,
    ): ManagedGame

    fun activate(game: ManagedGame) {}

    fun Route.registerGameRoutes(
        gamesManager: GamesManager,
        mapper: RunningGamesResponseMapper,
    ) {}
}
```

Notes:
- **`create(...)`**: Receives resolved `User` entities from `GamesManager` (so
  `UserDao` lookup and `UnknownPlayerException` handling stay centralized),
  decodes `configJson` into the game's typed config (throwing a clear
  validation exception on malformed JSON/invalid player counts), constructs the
  typed `ManagedGame`, and persists initial state if applicable.
- **`restore(...)`**: Reconstructs the typed `ManagedGame` from persisted state
  and validates roster integrity.
- **`activate(...)`**: Runs optional post-registration side effects (for
  example, Contacts attaches push-notification observation and starts AI
  runners; Tricks has no AI/notifications unless explicitly added).
- **Typed lookups preserved (`AGENTS.md` compliance):**
  - `GamesManager` remains generic (`game(id): ManagedGame?`,
    `createGame(type, players, configJson)`).
  - Typed lookup helpers live alongside each plugin (for example,
    `fun GamesManager.contactsGame(id: String): ContactsGame? = game(id) as? ContactsGame`
    and `fun GamesManager.tricksGame(id: String): ServerTricksGame? = game(id) as? ServerTricksGame`),
    used only by that game's own routes/tests. `Application.module()` never
    casts or inspects generic `ManagedGame` instances.

### 2. `ServerGameContext`

A small context passed by `GamesManager` into `create` / `restore` so plugins
never touch `GamesManager` internals directly:

- `newMetadata(type: String, playerUids: List<String>): GameMetadata`
- `nextPlayerId(): String`
- `now(): Instant`
- `persist(record: StoredGame)` (or `GameRepository` once extracted)
- `scope: CoroutineScope` (for background observers/AI tied to server lifecycle)

### 3. Game-agnostic `GamesManager`

`GamesManager` keeps only:
- Registry state (or delegates to `ManagedGameRegistry` from
  `plans/local-games-manager.md`)
- `UserDao` (resolving `GamePlayer(uid)` to `User`)
- `GameDao` / `GameRepository` (listing persisted games and storing records)
- `plugins: Map<String, ServerGamePlugin>` (indexed by `plugin.type`, validated
  for unique `type` keys)

`GamesManager` has **zero imports** from `cz.kotu.game.contacts.*` or
`cz.kotu.game.tricks.*`, and does not depend on `PushNotificationService` or
`ContactsAiStart`.

### 4. Extracted per-game plugin packages

- **Contacts (`server/.../contacts/` or `cz.kotu.game.contacts.server`):**
  - `ContactsServerPlugin`
  - `ContactsGame`, `ManagedContactsPlayer`, `PersistingContactsGameFacade`,
    `ServerContactsGameFacade`
  - Contacts push notification observer (`PushNotificationService`) and AI
    lifecycle (`ContactsAiStart`)
  - `contactsGameRoutes(...)`
- **Tricks (`server/.../tricks/` or `cz.kotu.game.tricks.server`):**
  - `TricksServerPlugin`
  - `ServerTricksGame`, `ServerTricksGameFacade`, Tricks persistence/restore
  - `tricksGameRoutes(...)`

### 5. Dependency injection (`kotlin-inject`)

- Use `@IntoSet` multibinding on `ServerGamePlugin` providers in
  `ServerBindings` / `ServerComponent` (and `TestServerComponent` / `TestFakes`
  for deterministic tests).
- `GamesManager` receives `Set<ServerGamePlugin>`.
- `GameRoutes` receives `Set<ServerGamePlugin>` (or delegates route
  installation per plugin) and dispatches `POST /api/games` generically through
  `gamesManager.createGame(request.type, request.players, request.config)`.

---

## Relation to `plans/local-games-manager.md`

- Both plans share the same separation of concerns:
  - `ManagedGameRegistry` (`core`) owns ID generation, collision checks, lookup,
    and `runningGames` flow.
  - Game-type implementations live **outside** the registry as per-game
    strategies/factories.
- On the client (`LocalGamesManager`), local games (`GotFive`, local `Contacts`,
  local `Tricks`) can follow the same pattern via `LocalGamePlugin` or typed
  local factories over `ManagedGameRegistry` when `plans/local-games-manager.md`
  is implemented later.
- Server-only capabilities (`UserDao`, Firebase UID mapping, HTTP routes, AI
  runners, push notifications) stay exclusively in `ServerGamePlugin`
  implementations in `server`.

---

## Implementation phases

### Phase 1 — Introduce `ServerGamePlugin` and `ServerGameContext`

- Define `ServerGamePlugin` and `ServerGameContext` in `server`.
- Update `GamesManager` to accept `Set<ServerGamePlugin>` and expose
  `createGame(type, players, configJson)` while temporarily keeping any legacy
  test helpers only if needed during migration.
- Update `ServerBindings` / `TestServerComponent` for `@IntoSet` plugin
  bindings.

### Phase 2 — Extract `ContactsServerPlugin`

- Move `ContactsGame`, `ManagedContactsPlayer`, creation, persistence/restore,
  push-notification observation, and AI runner lifecycle out of `GamesManager`
  into `ContactsServerPlugin`.
- Move Contacts routes out of `GameRoutes.kt` into `ContactsServerPlugin` /
  `ContactsRoutes.kt`.
- Remove `PushNotificationService` and `ContactsAiStart` dependencies from
  `GamesManager`.
- Migrate `GamesManagerTest` Contacts tests to test `ContactsServerPlugin` +
  `GamesManager` cleanly.

### Phase 3 — Extract `TricksServerPlugin`

- Move Tricks creation, config decoding, persistence/restore, and Tricks routes
  out of `GamesManager` / `GameRoutes` into `TricksServerPlugin`.
- Remove all Tricks imports and constants from `GamesManager`.

### Phase 4 — Clean up `GameRoutes` and verify

- Make `POST /api/games` in `GameRoutes.kt` dispatch via
  `gamesManager.createGame(...)` with consistent HTTP status mapping
  (`UnsupportedGameTypeException` / `InvalidGameConfigException` /
  `UnknownPlayerException` -> `400 Bad Request`).
- Verify `server:test`, `core:jvmTest`, and `app:shared:compileKotlinJvm` (with
  user authorization before running Gradle).
