# Graph Report - alpha player  (2026-12-10)

## Corpus Check
- 49 files · ~125,725 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 72 file(s) not represented in the graph (top: .xml 63, .m3u 3, .properties 2)

## Summary
- 1300 nodes · 3093 edges · 67 communities (39 shown, 28 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 59 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `76323150`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- CatalogDao
- CredentialStore
- PlayerActivity
- Test
- PlayerEngine
- BrowseFragment.kt
- XtreamAccount
- LoginActivity.kt
- InterventionType
- HomeAndLists.kt
- .buildRequest
- DataLayerTest.kt
- NetworkSimulation
- Repository
- Test
- XtreamParser
- DiagCode
- DiagnosticsFragment.kt
- Test
- ReconnectController
- Showcase.kt
- DeviceDiagnostics
- Detail.kt
- Alpha Player — Audit du projet existant
- ErrorKind
- Db.kt
- PlaybackProfile
- Finding
- MetricsSnapshot
- MainActivity
- fake_xtream.py
- TileAdapter
- NetworkProbe.kt
- AlphaApp.kt
- Redact
- Settings
- EngineState
- ReconnectControllerTest
- ThrottlingDataSource
- AutoPilotFragment.kt
- Reason
- SpeedTest.kt
- Test
- EngineLogicTest.kt
- Common.kt
- BufferLevel
- EpgAndSeries.kt
- SettingsFragment
- XtreamParserTest
- RedirectGuard.kt
- SpeedTier
- PcmOnlyAudioSink
- .intervention
- .download
- StallVerdict
- Phase
- SpeedResult
- .onTick
- .buildAudioSink

## God Nodes (most connected - your core abstractions)
1. `PlayerActivity` - 63 edges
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

## Communities (67 total, 28 thin omitted)

### Community 0 - "CatalogDao"
Cohesion: 0.10
Nodes (3): CatalogDao, HistoryEntity, StreamEntity

### Community 1 - "CredentialStore"
Cohesion: 0.13
Nodes (9): Account, CredentialStore, Encryption, KEYSTORE, NONE_STORED, PRIVATE_STORAGE_ONLY, M3u, Stored (+1 more)

### Community 2 - "PlayerActivity"
Cohesion: 0.05
Nodes (10): PlayRequest, SeekSteps, formatDuration(), toast(), PanelMode, CATEGORY, FAVORITES, RECENT (+2 more)

### Community 4 - "Test"
Cohesion: 0.10
Nodes (9): NetInputs, SmartDoctor, LoopGuard, DecoderStallTest, LoopGuardTest, PlaylistUrlTest, RedirectGuardTest, SeekStepsTest (+1 more)

### Community 6 - "BrowseFragment.kt"
Cohesion: 0.07
Nodes (6): BrowseFragment, BrowseUi, BrowseViewModel, SearchFragment, SearchUi, SearchViewModel

### Community 7 - "XtreamAccount"
Cohesion: 0.13
Nodes (4): XtreamAccount, XtreamApi, XtreamUrls, XtreamUrlsTest

### Community 8 - "LoginActivity.kt"
Cohesion: 0.19
Nodes (7): Done, Failed, Idle, LoginActivity, LoginState, LoginViewModel, Working

### Community 9 - "InterventionType"
Cohesion: 0.11
Nodes (18): Intervention, InterventionType, BUFFER_LOWERED, BUFFER_RAISED, LIVE_RESYNC, MEMORY_PRESSURE, NETWORK_BACK, QUALITY_CHANGED (+10 more)

### Community 10 - "HomeAndLists.kt"
Cohesion: 0.14
Nodes (7): HomeFragment, HomeRow, HomeUi, HomeViewModel, ListFragment, ListViewModel, openTile()

### Community 11 - ".buildRequest"
Cohesion: 0.29
Nodes (3): SourceResolver, SourceCandidate, SourceResolverTest

### Community 12 - "DataLayerTest.kt"
Cohesion: 0.14
Nodes (5): StreamType, M3uEntry, M3uParser, b64(), M3uParserTest

### Community 14 - "Repository"
Cohesion: 0.13
Nodes (5): CategoryEntity, Repository, SyncState, ApiException, XtreamAuth

### Community 16 - "XtreamParser"
Cohesion: 0.23
Nodes (5): EpgListing, RawCategory, RawStream, VodInfo, XtreamParser

### Community 17 - "DiagCode"
Cohesion: 0.10
Nodes (20): DiagCode, ACCESS_DENIED, CLEARTEXT_BLOCKED, CODEC_INCOMPATIBLE, CONNECTION_INTERRUPTED, CONNECTION_UNSTABLE, DECODING_OVERLOAD, FREQUENT_BUFFERING (+12 more)

### Community 19 - "Test"
Cohesion: 0.21
Nodes (3): AutoTuner, AutoTunerTest, RecoveryTest

### Community 21 - "ReconnectController"
Cohesion: 0.14
Nodes (9): Cancellable, ReconnectController, ReconnectPolicy, State, IDLE, SCHEDULED, WAITING_NETWORK, OneShot (+1 more)

### Community 22 - "Showcase.kt"
Cohesion: 0.10
Nodes (6): Holder, ShowcaseFragment, ShowcaseUi, ShowcaseViewModel, ShowRow, ShowRowAdapter

### Community 24 - "Detail.kt"
Cohesion: 0.13
Nodes (6): Episode, EpisodeOrder, apiMessage(), DetailActivity, metaLine(), SeriesActivity

### Community 25 - "Alpha Player — Audit du projet existant"
Cohesion: 0.05
Nodes (38): 10. Risques techniques, 11. Plan d'évolution priorisé, 12. Essai réel contre le fournisseur (4 décembre 2026, émulateur), 13. Décision ouverte : trafic HTTP en clair, 14. Second fournisseur et corrections associées (4 décembre 2026, émulateur), 15. Version bêta 1.0.0-beta1 (4 décembre 2026), 16. Version 1.0.0 (5 décembre 2026), 17. Version 1.1.0 (5 décembre 2026) — essais sur émulateur uniquement (+30 more)

### Community 26 - "ErrorKind"
Cohesion: 0.11
Nodes (14): ErrorClassifier, ErrorKind, AUTH, BEHIND_LIVE, CLEARTEXT, DECODER, NETWORK, NOT_FOUND (+6 more)

### Community 27 - "Db.kt"
Cohesion: 0.10
Nodes (7): AlphaDb, ChannelHealthEntity, EpgEntity, FavoriteEntity, HiddenCategoryEntity, LockedCategoryEntity, StreamPrefEntity

### Community 28 - "PlaybackProfile"
Cohesion: 0.17
Nodes (7): BufferParams, BufferPolicy, NetTimeouts, PlaybackProfile, AUTO, QUALITY, STABILITY

### Community 29 - "Finding"
Cohesion: 0.15
Nodes (12): Finding, ALL_GOOD, DECODING_PROBLEM, HIGH_LATENCY, INSUFFICIENT_DATA, LOW_INTERNET_RATE, NO_CONNECTIVITY, PACKET_LOSS (+4 more)

### Community 30 - "MetricsSnapshot"
Cohesion: 0.11
Nodes (6): ErrorRecord, MetricsSnapshot, PlaybackStatsHub, SessionMetrics, StabilityScore, MetricsTest

### Community 32 - "fake_xtream.py"
Cohesion: 0.14
Nodes (5): b64(), Handler, movies(), poster(), series()

### Community 33 - "TileAdapter"
Cohesion: 0.13
Nodes (5): Holder, TextRow, TextRowAdapter, Tile, TileAdapter

### Community 34 - "NetworkProbe.kt"
Cohesion: 0.14
Nodes (4): NetworkProbe, PingResult, ProbeResult, toInputs()

### Community 36 - "AlphaApp.kt"
Cohesion: 0.06
Nodes (6): AlphaApp, AppGraph, UpdateInfo, Updater, VersionCompare, V11Test

### Community 39 - "EngineState"
Cohesion: 0.22
Nodes (9): Ended, EngineState, Failed, Idle, Loading, Paused, Playing, Reconnecting (+1 more)

### Community 40 - "ReconnectControllerTest"
Cohesion: 0.27
Nodes (3): FakeScheduler, ReconnectControllerTest, Task

### Community 42 - "AutoPilotFragment.kt"
Cohesion: 0.16
Nodes (9): Diagnosis, Severity, CRITICAL, INFO, OK, WARNING, AutoPilotFragment, AutoPilotViewModel (+1 more)

### Community 43 - "Reason"
Cohesion: 0.33
Nodes (6): Reason, AUTH, CLEARTEXT, FORMAT, HTTP, NETWORK

### Community 45 - "Test"
Cohesion: 0.20
Nodes (3): SpeedVerdict, SpeedVerdictTest, StallPolicyTest

### Community 46 - "EngineLogicTest.kt"
Cohesion: 0.22
Nodes (7): RecoveryAction, FAIL, RESUME_LIVE, RETRY, SWITCH_SOURCE, RecoveryPlanner, Scheduler

### Community 52 - "BufferLevel"
Cohesion: 0.19
Nodes (6): BufferLevel, LARGE, NORMAL, SMALL, XLARGE, BufferPolicyTest

### Community 53 - "EpgAndSeries.kt"
Cohesion: 0.12
Nodes (9): SeriesInfo, EpgFragment, EpgUi, EpgViewModel, Failed, Loading, Ready, SeriesUi (+1 more)

### Community 57 - "SpeedTier"
Cohesion: 0.33
Nodes (6): SpeedTier, FULL_HD, HD, INSUFFICIENT, SD, UHD

### Community 61 - "StallVerdict"
Cohesion: 0.40
Nodes (5): StallVerdict, FROZEN, SLOW, STUCK, WAIT

### Community 62 - "Phase"
Cohesion: 0.50
Nodes (4): Phase, DOWNLOAD, PING, UPLOAD

## Knowledge Gaps
- **100 isolated node(s):** `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED`, `NETWORK`, `HTTP` (+95 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 296 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **28 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PlayerEngine` connect `PlayerEngine` to `.onTick`, `.buildAudioSink`, `PlayerActivity`, `PlayerEngine.kt`, `Test`, `Settings`, `EngineState`, `NetworkSimulation`, `BufferLevel`, `ReconnectController`, `Alpha Player — Audit du projet existant`, `ErrorKind`, `PlaybackProfile`, `MetricsSnapshot`?**
  _High betweenness centrality (0.156) - this node is a cross-community bridge._
- **Are the 3 inferred relationships involving `PlayerActivity` (e.g. with `TileAdapter` and `toast()`) actually correct?**
  _`PlayerActivity` has 3 INFERRED edges - model-reasoned connections that need verification._
- **What connects `KEYSTORE`, `PRIVATE_STORAGE_ONLY`, `NONE_STORED` to the rest of the system?**
  _100 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `CatalogDao` be split into smaller, more focused modules?**
  _Cohesion score 0.10220673635307782 - nodes in this community are weakly interconnected._
- **Why does `PlayerActivity` connect `PlayerActivity` to `CatalogDao`, `TileAdapter`, `PlayerEngine`, `HomeAndLists.kt`, `DeviceDiagnostics`, `Detail.kt`, `Alpha Player — Audit du projet existant`?**
  _High betweenness centrality (0.113) - this node is a cross-community bridge._
- **Are the 5 inferred relationships involving `PlayerEngine` (e.g. with `LoopGuard` and `ReconnectController`) actually correct?**
  _`PlayerEngine` has 5 INFERRED edges - model-reasoned connections that need verification._
- **Should `CredentialStore` be split into smaller, more focused modules?**
  _Cohesion score 0.13333333333333333 - nodes in this community are weakly interconnected._