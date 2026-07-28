# Echoes

Echoes gives your Minecraft server, a *memory*.

Instead of treating a death, battle, discovery, or well-travelled place as a moment that disappears when the chat scrolls away, Echoes preserves selected activity as **echoes**, **history**, **ambient memories**, and **landmarks**. Players can discover the story of a place as they explore; staff can investigate what happened there; and long-lived servers gradually develop a record of their own culture.

## Requirements and installation

- **Server:** Paper `26.1.2` or newer.
- **Java:** 25
- **Storage:** SQLite is bundled in the release JAR; no external database or dependency plugin is required.

Download the `echoes-<version>.jar` from [GitHub Releases](https://github.com/Null-Codes/echoes/releases) or Modrinth, place it in `plugins/`, then restart Paper. On first start Echoes creates `plugins/Echoes/config.yml` and `plugins/Echoes/echoes.db`.

## The world-memory model

### Echoes: replayable moments

An **echo** is a short, discoverable replay tied to a world location. By default, Echoes records a tick-timed rolling scene containing player movement, posture, health, equipment, nearby participants, arrows, combat animations, and dropped items. When a configured creation event occurs, the buffer becomes an echo at that location. Death echoes are enabled by default. Boss-victory and raid-victory echoes are enabled by default. Portal transits and player departures remain opt-in under `echoes.milestones` so a fresh server never becomes noisy.

Players near an echo can feel that something happened there, list nearby echoes, and replay one. Replays use smooth, viewer-only player, mob, projectile, and item replicas. They are visual only: replicas are inert and cannot restore items, repeat damage, alter blocks, collide, run AI, or affect the world. They are a record of a moment, not a simulation with gameplay consequences.

Echoes are classified as PvP, PvE, environmental, milestone, or administrative. The source, reason, damage cause, and relevant attribution are stored as metadata for staff investigation. Expiration, per-chunk density, per-player rate limits, and a global cap keep the system from growing without bound.

### Persistent history: the factual layer

**History** is the durable event log underneath the atmosphere. It can record configured activities such as blocks being placed or broken, explosions, container opens, combat, deaths, kills, boss kills, raids, and custom events.

Players can search the public-facing history with `/history`. Staff can inspect storage and clean retained data through `/echoadmin history`. History is asynchronous and batched so normal gameplay does not wait on SQLite writes. Its retention period and enabled event types are intentionally configurable: not every SMP needs a year of block-level history.

### Ambient memories: the quiet layer

**Ambient memories** occasionally surface meaningful nearby history while a player is exploring. They are intentionally sparse: a player should feel that a place has a past, not receive a feed of every action that occurred there.

The system clusters nearby history, scores significance, applies cooldowns, and presents only eligible memories. Names in public memories are hidden by default; participants require a separate permission to see them.

### Landmarks: places that earned a story

A **landmark** is a named place with a radius, significance score, source history, and optional lore. A landmark can be created by staff, kept as a candidate for review, promoted from important echoes, or inferred from a cluster of historical events.

Landmarks move beyond raw telemetry: they let a server recognize locations such as the site of a battle, an old settlement, a first dragon kill, or a repeatedly contested bridge. Their lifecycle is deliberate:

- **Candidate** — worth reviewing, but not yet part of the public world memory.
- **Active** — visible and discoverable to players.
- **Hidden** — retained for staff, not shown publicly.
- **Archived** — preserved as old history without active discovery.
- **Rejected** — explicitly not used as a landmark.

Players can use `/echo landmark nearby` to discover nearby active landmarks and `/echo landmark history <id>` to read their history. Staff manage them with `/echoadmin landmark`.

### Investigation: the staff layer

**Investigation** is a focused workflow for moderators and administrators. `/echoadmin investigate` can search stored echoes by player, world, type, time window, or nearby radius; select a result; inspect its details; replay it; and safely teleport to it when appropriate.

This is designed for understanding events, not automatically punishing players. Treat the replay and history as server records that may need context.

## Player commands

- `/echo nearby` — list nearby echoes.
- `/echo replay <id>` — replay an echo; use its replay subcommands to pause, resume, change speed, or stop.
- `/echo toggle` — enable or disable personal discovery effects.
- `/echo memories on|off` — control personal ambient-memory presentation.
- `/echo landmark nearby` — find nearby active landmarks.
- `/echo landmark history <id>` — view a landmark's history.
- `/history` — search the public history allowed by the server.

## Administration

`echoes.admin` is the single administrative permission and defaults to OP. It grants access to `/echoadmin`:

- Echo lifecycle: `list`, `inspect`, `tp`, `delete`, and `reload`.
- History maintenance: `history`, `history stats`, `history debug`, and `history cleanup <days> confirm`.
- Investigation sessions: `investigate` and its search/replay controls.
- Landmark review and management: `landmark`.

The full player-facing permission list is declared in [`plugin.yml`](src/main/resources/plugin.yml).

## First-server checklist

1. Back up `plugins/Echoes/echoes.db` before each upgrade.
2. Read the default `config.yml`, especially `history.enabled-types`, retention, world allow/deny lists, echo limits, and expiration.
3. Start with an allowlist if only selected worlds should retain history.
4. After the first day, run `/echoadmin history stats` and review the stored-event volume.
5. Tune retention, active-echo limits, and ambient frequency to suit your player count and server culture.

## Privacy and data retention

Echoes can retain player names, UUIDs, locations, block interactions, combat, deaths, discoveries, and replayed equipment. This makes it powerful, but it also makes it an audit-like system.

Tell players what is retained, limit access to `echoes.admin`, choose a retention period appropriate for your community, and keep regular database backups. Public participant names for ambient memories and landmarks are disabled by default; do not grant the corresponding participant permissions casually.

## Developer API

Echoes exposes services through `ServicesManager`.

```java
RegisteredServiceProvider<EchoesEchoApi> registration =
    Bukkit.getServicesManager().getRegistration(EchoesEchoApi.class);
if (registration == null) {
  return; // Echoes is absent or disabled.
}
EchoesEchoApi echoes = registration.getProvider();
```

### Create an integration echo

Use `EchoesEchoApi#create` to create a location-bound echo from a quest, ceremony, dungeon, minigame, war, or any other plugin event. Creation is asynchronous and returns an `EchoCreationResult`; it still honors Echoes' configured world, capacity, cooldown, and persistence protections unless the request explicitly bypasses limits.

```java
EchoCreationRequest request = new EchoCreationRequest(
    EchoType.MILESTONE,
    EchoLocation.from(player.getLocation()),
    player.getUniqueId(),
    player.getName(),
    null, null, null,
    "quest_completed",
    List.of(),
    Map.of("quest_id", questId),
    "milestone",
    null,
    false,
    EchoCreationSource.EXTERNAL_API);

echoes.create(request).thenAccept(result -> {
  if (result.status() == EchoCreationStatus.CREATED) {
    // result.echo() contains the persisted Echo.
  }
});
```

Run Bukkit and entity operations on the server thread. The completion stage may finish off-thread because Echoes persists asynchronously; schedule any Bukkit work in its completion callback back onto the main thread.

### Other services

- `EchoesHistoryApi` records, queries, and subscribes to persistent history.
- `EchoesReplayApi` starts and controls replay sessions for a viewer.
- `EchoesLandmarkApi` creates history-backed landmarks and finds nearby landmarks.

All public interfaces are in `com.null_codes.echoes.api`. Treat request/result/model types as immutable values and preserve unknown metadata keys for forward compatibility.

## Support and license

Report reproducible issues through [GitHub Issues](https://github.com/Null-Codes/echoes/issues). Echoes is licensed under [Apache-2.0](LICENSE).