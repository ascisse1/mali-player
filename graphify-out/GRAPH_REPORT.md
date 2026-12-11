# Graph Report - alpha player  (2026-12-11)

## Corpus Check
- 50 files · ~126,409 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 76 file(s) not represented in the graph (top: .xml 67, .m3u 3, .properties 2)

## Summary
- 1313 nodes · 3119 edges · 65 communities (35 shown, 30 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 58 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `901b4d33`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- CatalogDao
- CredentialStore
- PlayerActivity
- Test
- PlayerEngine
- BrowseViewModel
- XtreamUrls
- LoginActivity.kt
- InterventionType
- V11Test
- XtreamAccount
- M3uParser
- NetworkSimulation
- Repository
- Test
- XtreamParser
- DiagCode
- DiagnosticsFragment.kt
- Test
- PlayerActivity.kt
- ReconnectController
- ShowRowAdapter
- DeviceDiagnostics
- Detail.kt
- Alpha Player — Audit du projet existant
- ErrorKind
- StreamEntity
- PlaybackProfile
- Finding
- MetricsSnapshot
- MainActivity
- fake_xtream.py
- XtreamParserTest
- Search.kt
- HiddenCategoryEntity
- AlphaApp.kt
- Redact
- Settings
- EngineState
- ThrottlingDataSource
- Reason
- SpeedTest.kt
- SpeedResult
- DataLayerTest.kt
- Showcase.kt
- BufferLevel
- EpgAndSeries.kt
- Common.kt
- AutoTuner
- RedirectGuard.kt
- SpeedTier
- PcmOnlyAudioSink
- Test
- StallVerdict
- SpeedTest
- .onTick
- .buildAudioSink
- XtreamApiTest
- EpgEntity

## God Nodes (most connected - your core abstractions)
1. `PlayerActivity` - 64 edges
2. `PlayerEngine` - 57 edges
3. `CatalogDao` - 47 edges
4. `Repository` - 39 edges
5. `StreamEntity` - 33 edges
6. `XtreamAccount` - 28 edges
7. `MainActivity` - 27 edges
8. `CredentialStore` - 24 edges
9. `ApiException` - 24 edges
10. `DiagCode` - 24 edges

## Surprising Connections (you probably didn't know these)
- `11. Plan d'évolution priorisé` --references--> `PlayerEngine`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/PlayerEngine.kt
- `18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit` --references--> `SpeedTest`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/diag/SpeedTest.kt
- `10. Risques techniques` --references--> `PlayerEngine`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/PlayerEngine.kt
- `10. Risques techniques` --references--> `PlayerActivity`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/ui/PlayerActivity.kt
- `18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit` --references--> `StallPolicy`  [INFERRED]
  docs/ALPHA_PLAYER_AUDIT.md → app/src/main/java/com/alpha/player/player/AutoPilot.kt

## Import Cycles
- None detected.

## Communities (65 total, 30 thin omitted)

### Community 1 - "CredentialStore"
Cohesion: 0.13
Nodes (9): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Stored (+1 more)

### Community 2 - "PlayerActivity"
Cohesion: 0.06
Nodes (9): PlayRequest, SeekSteps, toast(), PanelMode, CATEGORY, FAVORITES, RECENT, PlayerActivity (+1 more)

### Community 4 - "Test"
Cohesion: 0.10
Nodes (9): NetInputs, SmartDoctor, LoopGuard, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest, SeekStepsTest (+1 more)

### Community 7 - "XtreamUrls"
Cohesion: 0.17
Nodes (5): SourceResolver, XtreamUrls, XtreamAuth, SourceCandidate, XtreamUrlsTest

### Community 8 - "LoginActivity.kt"
Cohesion: 0.16
Nodes (8): apiMessage(), Done, Failed, Idle, LoginActivity, LoginState, LoginViewModel, Working

### Community 9 - "InterventionType"
Cohesion: 0.13
Nodes (15): InterventionType, BUFFER_LOWERED, BUFFER_RAISED, LIVE_RESYNC, MEMORY_PRESSURE, NETWORK_BACK, QUALITY_CHANGED, RECONNECT (+7 more)

### Community 10 - "V11Test"
Cohesion: 0.10
Nodes (7): VersionCompare, HomeRow, HomeUi, HomeViewModel, ListFragment, ListViewModel, V11Test

### Community 12 - "M3uParser"
Cohesion: 0.24
Nodes (3): M3uEntry, M3uParser, M3uParserTest

### Community 14 - "Repository"
Cohesion: 0.12
Nodes (3): CategoryEntity, Repository, SyncState

### Community 16 - "XtreamParser"
Cohesion: 0.23
Nodes (6): EpgListing, RawCategory, RawStream, SeriesInfo, VodInfo, XtreamParser

### Community 17 - "DiagCode"
Cohesion: 0.06
Nodes (30): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+22 more)

### Community 21 - "ReconnectController"
Cohesion: 0.16
Nodes (8): ReconnectController, ReconnectPolicy, State, IDLE, SCHEDULED, WAITING_NETWORK, OneShot, ReconnectFloorTest

### Community 22 - "ShowRowAdapter"
Cohesion: 0.10
Nodes (6): Holder, ShowcaseFragment, ShowcaseUi, ShowcaseViewModel, ShowRow, ShowRowAdapter

### Community 23 - "DeviceDiagnostics"
Cohesion: 0.08
Nodes (4): DeviceDiagnostics, ReportSection, DiagnosticsFragment, DiagViewModel

### Community 24 - "Detail.kt"
Cohesion: 0.12
Nodes (7): Episode, EpisodeOrder, formatDuration(), DetailActivity, metaLine(), SeriesActivity, openTile()

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.04
Nodes (41): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 15. Version bêta 1.0.0-beta1 (4 décembre 2026), 16. Version 1.0.0 (5 décembre 2026), 17. Version 1.1.0 (5 décembre 2026) — essais sur émulateur uniquement (+33 more)

### Community 26 - "ErrorKind"
Cohesion: 0.14
Nodes (12): ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND, OTHER (+4 more)

### Community 27 - "StreamEntity"
Cohesion: 0.11
Nodes (7): AlphaDb, ChannelHealthEntity, FavoriteEntity, HistoryEntity, LockedCategoryEntity, StreamEntity, StreamPrefEntity

### Community 28 - "PlaybackProfile"
Cohesion: 0.17
Nodes (7): BufferParams, BufferPolicy, NetTimeouts, PlaybackProfile, AUTO, QUALITY, STABILITY

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.11
Nodes (7): Intervention, ErrorRecord, MetricsSnapshot, PlaybackStatsHub, SessionMetrics, StabilityScore, MetricsTest

### Community 32 - "fake_xtream.py"
Cohesion: 0.14
Nodes (5): b64(), Handler, movies(), poster(), series()

### Community 33 - "XtreamParserTest"
Cohesion: 0.26
Nodes (3): b64(), reader(), XtreamParserTest

### Community 34 - "Search.kt"
Cohesion: 0.23
Nodes (3): SearchFragment, SearchUi, SearchViewModel

### Community 36 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (7): AlphaApp, AppGraph, UpdateInfo, Updater, NetworkProbe, PingResult, ProbeResult

### Community 39 - "EngineState"
Cohesion: 0.22
Nodes (9): Ended, EngineState, Failed, Idle, Loading, Paused, Playing, Reconnecting (+1 more)

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 46 - "DataLayerTest.kt"
Cohesion: 0.11
Nodes (12): Cancellable, ErrorClassifier, RecoveryAction, FAIL, RESUME_LIVE, RETRY, SWITCH_SOURCE, RecoveryPlanner (+4 more)

### Community 47 - "Showcase.kt"
Cohesion: 0.17
Nodes (3): StreamType, ApiException, BrowseUi

### Community 52 - "BufferLevel"
Cohesion: 0.19
Nodes (6): BufferLevel, LARGE, NORMAL, SMALL, XLARGE, BufferPolicyTest

### Community 53 - "EpgAndSeries.kt"
Cohesion: 0.17
Nodes (7): EpgFragment, EpgViewModel, Failed, Loading, Ready, SeriesUi, SeriesViewModel

### Community 54 - "Common.kt"
Cohesion: 0.06
Nodes (10): AccountsUi, Dialogs, Holder, liveTile(), TextRow, TextRowAdapter, Tile, TileAdapter (+2 more)

### Community 57 - "SpeedTier"
Cohesion: 0.15
Nodes (7): SpeedTier, FULL_HD, HD, INSUFFICIENT, SD, UHD, SpeedVerdict

### Community 61 - "StallVerdict"
Cohesion: 0.25
Nodes (7): StallPolicy, StallVerdict, FROZEN, SLOW, STUCK, WAIT, 18. Version 1.2.0 (10 décembre 2026) — stabilité et test de débit

### Community 62 - "SpeedTest"
Cohesion: 0.31
Nodes (5): Phase, DOWNLOAD, PING, UPLOAD, SpeedTest

## Knowledge Gaps
- **100 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+95 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 299 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **30 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `.onTick`, `.buildAudioSink`, `PlayerActivity`, `PlayerEngine.kt`, `Test`, `Settings`, `EngineState`, `NetworkSimulation`, `BufferLevel`, `ReconnectController`, `PlayerActivity.kt`, `Alpha Player — Audit du projet existant`, `ErrorKind`, `PlaybackProfile`, `MetricsSnapshot`?**
  _High betweenness centrality (0.146) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `toast()`) actually correct?**
  _`PlayerActivity` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _100 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.10510510510510511 - nodes in this community are weakly interconnected._
- **Why does `PlayerActivity` connect `PlayerActivity` to `PlayerEngine`, `PlayerActivity.kt`, `Common.kt`, `DeviceDiagnostics`, `Detail.kt`, `Alpha Player — Audit du projet existant`, `StreamEntity`?**
  _High betweenness centrality (0.093) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore` be split into smaller, more focused modules?**
  _Cohesion score 0.13333333333333333 - nodes in this community are weakly interconnected._