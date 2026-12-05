# Online Tricks Plan

Bring the existing Tricks game to authenticated online play, using Contacts as
the working example for server-authoritative games, without making Tricks
depend on Contacts-specific types or prematurely introducing a generic game
plugin framework.

## Current state

- **Done (Phase 1, Phase 2, initial Phase 3):**
  - `TricksNetworkAction` (`core/.../TricksNetworkProtocol.kt`) and
    `NetworkTricksGameFacade` (`core/.../NetworkTricksGameFacade.kt`) with
    common SSE retry/error handling (`GameSseErrorHandler`).
  - `ServerTricksGame` and `ServerTricksGameFacade` in `server`, plus
    `GamesManager.createTricksGame(...)` and `GamesManager.tricksGame(id)` with
    Firebase UID-to-`TricksPlayerId` server bindings.
  - Tricks state and roster persistence through `StoredGame`, including manager
    startup restoration and persistence after accepted actions.
  - Authenticated game-ID-scoped details, SSE, and action routes, plus
    `"tricks"` creation through `POST /api/games`. Tricks events expose only
    the requesting player's view state; the common game root returns metadata.
- **Remaining:**
  - **Deferred verification:** Run the full server test suite and verify
    restoration across a real server-process restart. Existing focused tests
    cover complete online gameplay and manager-level persistence restoration.
- **Verified in IntelliJ:** `ApplicationTest`, `GamesManagerTest`,
  `TricksGamePersistenceTest`, and `ServerTricksGameFacadeTest` pass, including
  authenticated complete-game play, simultaneous player streams, persistence,
  and restoring a playable game.
- **Done (Phase 4, shared UI):** The lobby can create either Contacts or
  Tricks with game-specific config payloads. Both online games use
  `game/{gameId}` navigation; the screen resolves common game metadata and
  dispatches to the typed game screen. Tricks initial player state comes from
  its SSE event stream rather than a duplicate view GET. The local multiplayer
  screen remains available. Online Contacts and Tricks screens are in separate
  files. The route integration test checks that both
  players with already-open SSE streams receive their own updated sanitized
  state after a successful action. A deterministic manager restoration test
  verifies persisted state and a legal post-restore action; full-game
  route verification now drives a reduced game through goal selection, card
  plays, trick resolution, game over, persisted state, and final player-scoped
  SSE views through `NetworkTricksGameFacade`.
- **Follow-up refactoring:** Extracting per-game server strategies/plugins out
  of `GamesManager` and `GameRoutes` is planned in
  `plans/server-game-plugins-plan.md` **after** online Tricks is complete. Until
  then, keep new Tricks persistence helpers and HTTP routes in dedicated
  Tricks-focused files (e.g., `TricksRoutes.kt`, persistence helpers next to
  `ServerTricksGame.kt`) with minimal delegation in `GamesManager` and
  `GameRoutes`.
- Tricks rules, an in-memory `TricksGameFacadeImpl`, and
  `TricksPlayerGameAdapter` already live in `core`.
- `TricksPlayerViewState` is already player-scoped: it includes that player's
  hand and opponents' card counts rather than opponents' hands.
- `GamesClient` and `GamesViewModel` use the shared game creation request and
  lobby stream for both supported online game types.
- The client routes online games by ID and uses the returned game type to
  render the corresponding typed screen.
- Contacts establishes the online pattern: a typed managed game, authenticated
  account-to-player lookup, a player facade, server-sent state events, and
  typed action requests.
- Tricks player IDs are game-local `TricksPlayerId` values. They are not
  authenticated account identities and must not be trusted as identity in an
  HTTP request. The game rules and state must not depend on Firebase UIDs or
  another authentication provider's subject format.

## Goals and boundaries

- Create, list, reopen, and play a Tricks game from authenticated clients.
- Keep the server authoritative for game creation, shuffling/dealing, turn and
  action validation, and state updates.
- Deliver only each authenticated player's `TricksPlayerViewState`; never
  serialize the full `TricksGameState` to clients.
- Keep game rules and network request/response DTOs in `core`; keep Ktor,
  database, profile lookup, and authentication integration in `server`.
- Keep authentication-provider identity at the server boundary. Resolve the
  authenticated principal and selected account references to game-local
  `TricksPlayerId` values before creating the game; game state, rules, facades,
  and game actions use only game-domain IDs. Do not make Firebase UID the
  canonical player ID or persist it in `TricksGameState`.
- Reuse existing lobby creation/listing and persistence infrastructure where
  suitable, while keeping game-specific construction, status, routes, and
  facades typed.
- Do not add a generic action dispatcher, plugin system, or new client
  persistence/synchronization layer for this feature.

Out of scope: GotFive networking (GotFive remains client-only), spectators,
reconnect/resume protocol changes, rematches, cross-device state
synchronization beyond the existing server game record, push notifications, AI
players, and new trick-taking variants.

## Proposed design

### Player identity and state

- Create the server roster from the selected authenticated accounts in lobby
  order. Resolve their account references and profiles through the server's
  identity boundary; use resolved usernames for display.
- Assign each roster entry a unique, generated `TricksPlayerId`. Keep the
  association between that game-local ID and the server's authenticated
  principal/account reference in the typed server runtime (or reconstruct it
  from persisted roster data). Keep the association out of core game state and
  never accept a player ID from the client as proof of membership.
- On every state subscription and action, resolve the authenticated principal
  to a roster entry. Reject non-members before creating a player facade. The
  game runtime must not require Firebase-specific identity data to operate.
- Use `TricksPlayerGameAdapter` to derive a per-player view from the canonical
  `TricksGameFacade`. Ensure the full state, including all hands, remains
  server-only. Add privacy tests that inspect the serialized network view, not
  just the in-memory view type.
- Keep `chooseGoal` and `playCard` as typed operations. Define a serializable,
  sealed `TricksNetworkAction` in `core` with goal-selection and card-play
  variants. Send card/goal values as data; the server resolves them and calls
  the typed player facade, which delegates validation to core rules.

### Server runtime and persistence

- Add a typed `TricksGame : ManagedGame`, carrying common `GameMetadata`,
  `TricksGameFacade`, and the authenticated-principal-to-game-player
  association. Keep account identity out of common game metadata if that
  metadata is intended to be game-provider agnostic. Expose a typed
  `tricksGame(id)` lookup from `GamesManager`; route code must not inspect or
  cast generic managed-game entries.
- Add `createTricksGame` using the existing shared `CreateGameRequest` fields:
  stable discriminator `"tricks"`, selected account references, and serialized
  `TricksGameConfig`. Keep any account-reference transport contract
  authentication-provider neutral; adapt the current Firebase principal only
  at the server edge. Validate supported player counts and config before
  registering a game. Generate/deal the game on the server.
- Persist serialized Tricks state and its player roster using the existing
  stored-game mechanism. Restore `"tricks"` records into typed runtimes and
  resume their status flow. Keep migrations unchanged unless inspection during
  implementation proves the existing schema cannot store the record.
- Keep Contacts notifications and AI lifecycle out of Tricks creation and
  activation paths.

### HTTP and client integration

- Do not repeat the game type in URLs for game-scoped operations: the game ID
  identifies the runtime, and the server can resolve its type. Use:
  - `GET /api/games/{gameId}` for common, member-authorized game metadata
    (`RunningGame`), allowing clients to resolve the type without game-specific
    payloads at the root.
  - `GET /api/games/{gameId}/events` for the authenticated player's sanitized
    view-state SSE stream. The initial event supplies the initial view; do not
    add a duplicate Tricks view-state GET.
  - `POST /api/games/{gameId}/actions` for game-specific typed actions.
- Keep each game's DTOs and facade methods typed. Resolve the game ID through
  typed `GamesManager` lookups and dispatch to the matching implementation;
  do not introduce a generic action DTO or cast/inspect `ManagedGame` in
  `Application.module()`. Unknown IDs return 404, and a known game with an
  unsupported operation or action returns an explicit error.
- The existing Contacts paths (`/contacts`, `/contacts/events`, and
  `/contacts/actions`) remain compatible for now. Migrating Contacts to the
  shared game-scoped paths is a separate follow-up; avoid changing its current
  routes as a side effect of adding Tricks. Its `/contacts` endpoint remains
  game-specific details, distinct from the common game metadata resource.
- Reuse the lobby `POST /api/games`, `/api/games`, and `/api/games/events`
  endpoints. Allow `"tricks"` creation, decode its config as
  `TricksGameConfig`, and map invalid config, unknown players, missing games,
  and non-member access to explicit HTTP errors.
- Add `NetworkTricksGameFacade` in `core`, implementing
  `TricksPlayerFacade`. It should stream `TricksPlayerViewState`, submit typed
  actions, handle authorization/not-found errors, and follow the existing
  Contacts SSE cancellation/retry conventions without duplicating unrelated
  Contacts log behavior.
- Add a Tricks game screen/view model that consumes the player facade and the
  authenticated client's game ID. Route lobby selections by `RunningGame.type`
  to the corresponding game screen.
- **Deferred, not a prerequisite for online play — lobby status rendering:**
  decide later whether the lobby uses a generic cross-game status vocabulary
  (for example, "player's turn" and "game over") or delegates status rendering
  to a game-specific renderer selected by game type. Do not add Tricks domain
  types to shared game contracts as part of the initial networking work.
- Make game creation configuration type-aware. Preserve the current Contacts
  defaults and behavior; do not send the Contacts JSON config for a Tricks
  game. Provide a small Tricks configuration/default path without coupling
  `GamesViewModel` to game rules beyond the selected game type.

## Implementation phases

### Phase 1 — Network contract and core adapter

- Define `TricksNetworkAction` and any small shared details DTOs in `core`.
- Implement `NetworkTricksGameFacade` against the server event/action contract.
- Confirm every polymorphic or nested type on the wire is serializable and
  accessible to the serialization plugin.
- Add core tests for action encoding/decoding and network facade behavior,
  including cancellation and non-success responses.

### Phase 2 — Server typed runtime

- Add typed `TricksGame` and authenticated-principal-to-`TricksPlayerId`
  membership mapping, isolated from core state.
- Implement server creation with deterministic test seams for ID generation,
  time, shuffle, and starting player where appropriate.
- Add `GamesManager.tricksGame(id)` and `"tricks"` persistence/restore.
- Test creation validation, membership, legal/illegal actions, hidden-hand
  sanitization, persistence round-trip, and restoration.

### Phase 3 — Routes and multi-client transport

- Add Tricks details, SSE, and action routes with Firebase authentication and
  per-request membership checks.
- Add route tests for authorized player, authenticated non-member, missing
  game, invalid body/config, and valid/invalid actions.
- Verify that two independent clients observe state changes and that each
  receives only its own hand on already-open SSE streams and after reconnecting.

### Phase 4 — Lobby and shared UI

- Allow Tricks in the existing game creation flow with a type-appropriate
  config and supported player count.
- Add type-based game navigation and a network-backed Tricks game
  view-model/screen while retaining the local multiplayer screen as a
  development/test entry point.
- Surface loading, action, connection, authorization, and game-not-found
  states consistently with the existing Contacts experience.
- Test navigation, creation request shape, and game state rendering.

### Phase 5 — End-to-end verification

- [x] Exercise a complete game using at least two authenticated client sessions
  (goal selection when enabled, legal card plays, trick resolution, game over).
- [ ] Restart the server process and verify the persisted game restores with
  the same roster, current phase, hands, and playable state (deferred).
- [ ] Run the full server test suite (deferred; do not run Gradle without user
  authorization).

## Acceptance criteria

- An authenticated user can create a Tricks game with other registered
  players, and it appears in the shared lobby as type `"tricks"`.
- Only roster members can read a game's details/events or submit actions.
- The server rejects out-of-turn goal selection/card play and other illegal
  actions using the existing core rules.
- Each client receives its own hand and no opponent hand or full server state.
- Valid actions are reflected to all players through the event stream.
- A Tricks game survives server restart through the existing persistence
  mechanism.
- Contacts creation, routes, serialization, lobby status, and gameplay remain
  unchanged.
