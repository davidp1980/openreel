# Changelog

## [1.0.82] - 2026-12-29

### Fixed

- **Keystore recovery (`TokenStore`):** retry opening `EncryptedSharedPreferences` and reset the unreadable encrypted store instead of crashing on every startup if the Android Keystore becomes corrupted.
- **MP4 buffering with interleaved audio/video (`OverflowLoadControl`, `Media3Factory`):** subclass `DefaultLoadControl` to allow temporary overflow loading up to 2× target buffer (capped at 40% of JVM max heap) while less than 15 s of combined audio/video is buffered.
- **HDR and resolution detection (`HdrType`, `Quality`):** stop classifying audio tags (`Dolby Atmos`, `Dolby Digital`, `Dolby TrueHD`) as Dolby Vision or `HDRip`/`HDRezka` as HDR10; classify `1080p UHD BluRay` and `Wolfmax4k 1080p` as `1080p`, ignore `224kbps` and substring `sd` false positives, and recognize `480p`/`576p`/`DVDRip`/`XviD` as `SD`.
- **Season pack episode selection (`EpisodeNames`, `ResolveStreamUseCase`, `CatalogRepositoryImpl`):** avoid matching audio channel tags (`DDP5.1`, `2.0`, `7.1`) as episodes, recognize `T02E04`/`Cap.305`/`Temporada X Capítulo Y`, scope loose episode numbers to matching season folders, fail instead of playing the largest unrelated episode from multi-file packs, and validate season ranges/explicit seasons so `S02 Complete` is rejected when searching season 1.
- **Popular TV filtering (`CatalogRepositoryImpl`):** exclude News (`10763`), Soap (`10766`), and Talk (`10767`) genres from popular TV rows.
- **Open-ended skip segments & malformed credits (`IntroDbRepository`, `PlayerViewModel`):** ignore `intro`/`recap` segments without an end timestamp and ignore `outro`/`post_credits` markers in the first half of playback.
- **Unaired next episode guards (`DetailsViewModel`, `CatalogRepositoryImpl`):** propagate season premiere dates and prevent `nextEpisodeAfter` and post-watch auto-advance from pointing to unaired future episodes or seasons.
- **Preserve watched state on rewatch (`WatchProgress`, `WatchProgressRepositoryImpl`):** keep `isWatched = true` while allowing `isResumable = true` during rewatches, and restore watched state when removing a rewatched item from Continue Watching (backwards-compatible `"w"` prefix).
- **Addon error slate protection (`SourceFailoverController`, `PlayerViewModel`):** reject impossible-bitrate error slates even on the last source and prevent them from saving progress, marking watched, or scrobbling to Trakt.
- **Credits Trakt scrobble & expired debrid link renewal (`PlayerViewModel`):** send `ScrobbleAction.STOP` when stopping during credits (`>= 93%`), and automatically re-resolve the same source at the current position on `ERROR_CODE_IO_BAD_HTTP_STATUS` after playback has started.
- **New Episodes candidate slots (`NewEpisodes`):** reserve slots for followed and My List shows so large Trakt watch histories cannot evict them from the candidate cap.
- **External subtitle archive & search reliability (`SubtitleRepositoryImpl`, `SubtitleCoordinator`):** read ZIP entry names with ISO-8859-1 on API 24+ so Spanish names (`ñ`/accents) unpack cleanly, detect GZIP subtitle extensions, reuse `EpisodeNames.pick` inside archives, report provider failures/timeouts via `IOException` when no subtitles are returned, deduplicate non-hash `OpenSubtitles.com` results already returned by the Stremio `OpenSubtitles` addon, and trigger full external subtitle search when only forced embedded subtitles exist for foreign audio.

### Improved

- **Instant Details preview (`DetailsViewModel`):** render the selected catalog item immediately for adult profiles while full TMDB details load in the background, keeping kids profiles gated on age rating.

## [1.0.81] - 2026-12-27

### Added

- **Stereoscopic 3D source filter (`Video3d`, `SourceExclusions`, `SettingsScreen`, `MediaBadges`, `DetailsScreen`):** automatically hides 3D releases (`SBS`, `HSBS`, `OU`, `TAB`, `BD3D`, `3D MVC`, `Anaglyph`, etc.) that show split images on 2D TVs, enabled by default with a **3D content / Contenido 3D** toggle in Settings, a `3D` badge on matching sources, and false-positive guards for `SBS` broadcast networks and 2D rips of titles containing `3D`. The Details **Show all / Mostrar todas** chip appears when hidden sources exist so you can override temporarily.

### Fixed

- **Ignore brief playback in "Because you watched" (`WatchProgress`, `HomeViewModel`):** short checks no longer seed recommendation rows; titles now require being watched or having meaningful playback (`≥ 25%` and `≥ 5 min`) while remaining resumable in **Continue Watching**.
- **Top-bar startup focus and predictable D-pad arrow navigation (`MainScreen`, `TopNavBar`, `Billboard`, `HomeScreen`, `MyListScreen`, `SearchScreen`, `EpisodeCenterScreen`, `LiveTvScreen`, `MinigamesHubScreen`):**
  - Start focus in the top navigation bar immediately without blocking focus while Home loads.
  - Fix the tab-switch focus jump bug where arrowing horizontally in the top bar re-triggered entering content.
  - Chain `Left`/`Right` focus linearly across `Profile → tabs → Search → Settings` with edge containment, and contain horizontal edges inside content.
  - Wire consistent `Up` exit back to the active top-bar tab across every section (including My List filter rows, Live TV header buttons, Search keyboard top row, Episodes top row, Home error retry, and single-item Featured Carousel).

## [1.0.80] - 2026-12-21

### Added

- **Instant top-bar section switching with D-pad arrows (`TopNavBar`, `MainScreen`):** moving horizontally across the center section pills (*Home*, *Movies*, *TV*, *Documentaries*, *Live*, *Episodes*, *Calendar*, *My List*, *Minigames*) switches sections immediately without requiring OK, while keeping Search and Settings click/Down-activated and preserving OK/Down to enter content.
- **FFmpeg software audio decoding with automatic fallback (`core:media`, `PlayerViewModel`, `SettingsScreen`):** bundled `org.jellyfin.media3:media3-ffmpeg-decoder` for DTS, TrueHD, and Dolby decoding to PCM, added **Software audio decoding (FFmpeg)** and **Auto software audio on error** toggles in Settings, and automatically retries on FFmpeg at the same playback position if the device audio decoder fails.
- **Playback speed, sleep timer, and `MediaSession` (`PlayerViewModel`, `PlayerTracks`, `PlayerScreen`, `SleepTimerController`, `AppNavHost`):**
  - Cycle playback speed (`1×`, `1.25×`, `1.5×`, `2×`, `0.75×`) from the in-player Tracks panel, switching compressed passthrough audio tracks to PCM automatically while away from `1×`.
  - Add sleep timer (`Off`, `15 / 30 / 45 / 60 / 90 min`, `End of episode`) pausing playback and returning to Home when finished.
  - Expose an Android `MediaSession` so system controls, HDMI-CEC/Bluetooth remotes, and TV integrations see and control playback.
- **Next-generation external subtitles (`OpenSubtitlesComProvider`, `OpenSubtitlesHash`, `PlayerSpeechReader`, `SubtitleCoordinator`, `SubtitleAppearanceStyle`):**
  - Added official **OpenSubtitles.com** API support (optional API key in Settings / phone config) with **file-hash matching** (`moviehash` / Stremio `videoHash`) so exact-file subtitles attach immediately as already in sync without running synchronization.
  - Show downloaded external subtitles immediately and run synchronization in the background (with a 40 s budget), falling back to **WebRTC VAD audio speech detection** when a video has no embedded text reference tracks.
  - Added **Subtitle area** (`Image` / `Full screen`) to place subtitles inside widescreen black bars, `5 %` size steps, `±50 ms` fine sync steps, and per-series remembered external subtitles.
  - Improved `SubDL` to query API v1 (up to 30 results) with v2 fallback, and retired the broken `Podnapisi` provider from active searches.
- **Series source memory & broken sources (`SourceMemory`, `DetailsViewModel`, `DetailsScreen`, `SettingsRepositoryImpl`, `SettingsScreen`):**
  - Remember the last working release group, quality, and provider per TV series so the next episode automatically prefers a matching cached/direct source.
  - Hold OK on any source in the Details source picker to mark it as broken (hidden globally by hash for 60 days), with a **Broken sources** restore card in Settings.

## [1.0.79] - 2026-12-12

### Added

- **Extensible Minigames section & per-profile high scores (`NavTab.MINIGAMES`, `TopNavBar`, `MainScreen`, `AppNavHost`, `:feature:minigames`, `MinigameScoresRepository`, `ProfileDataCleaner`):**
  - Add a **Minigames / Minijuegos** tab to the top navigation bar (available on both standard and kids profiles, with horizontal scroll and tighter pill spacing for 1080p TVs) opening an extensible catalog hub (`MinigameCatalog`, `MinigamesHubScreen`) with crisp pixel-art previews and per-profile high-score badges persisted in `SharedPreferences`.
- **Native port of «Guerra de naranjas» (`OrangeWarEngine`, `OrangeWarSprites`, `OrangeWarRenderer`, `OrangeWarAudio`, `OrangeWarScreen`):**
  - Port the retro pixel-art arcade game natively to Kotlin + Jetpack Compose Canvas (`256×144` double-buffered bitmap scaled with `FilterQuality.None`) with PCM chiptune sound effects and music via `AudioTrack` (API 21+), AI rival, 1P vs CPU and 2P modes, pause menu, and full support for TV D-pad remotes, USB/Bluetooth keyboards, and dual Bluetooth gamepads.

## [1.0.78] - 2026-12-12

### Fixed

- **Return to profile picker on TV off / backgrounding (`MainActivity`, `AppNavHost`, `SelectedContentHolder`):**
  - Clear active item/playback state and navigate back to the profile selector (`profiles`) on `ACTION_SCREEN_OFF` (from any screen except setup/profiles) and on `onStop()` from content screens (`main`, `details`, `person`, `player`) so turning off the TV protects kid profiles on the next launch.
- **Prevent Russian / unexpected foreign dubs when opening cast or related titles (`TmdbDto`, `CatalogRepositoryImpl`, `SpanishAudio`, `PrioritizeSourcesUseCase`, `DetailsViewModel`, `PlayerViewModel`, `SourceFailoverController`):**
  - Propagate TMDB `original_language` through Details and `PlaybackMedia`, detect Cyrillic and Russian tracker releases (`RuTracker`, `Rutor`, `Kinozal`, `RUS`) in `parseLanguages` (including `fileName`), and follow `sourceSortConfig.languagePreference` in `torrentioStreams`.
  - Deprioritize foreign-only dubs (`-2`) and ignore Spanish subtitle flags on Russian tracker releases during source scoring, wait for pending Spanish providers in `DetailsViewModel` before starting playback when Spanish is preferred, apply ordered preferred audio tracks (`Spanish → originalLanguage → English` or `originalLanguage → English → Spanish`) in `PlayerViewModel`, and automatically skip single-language foreign dubs (while preserving original-language Russian films and untagged tracks).

## [1.0.76] - 2026-12-11

### Added

- **Per-profile AliTheme (`AppTheme`, `LeopardPattern`, `Tokens`, `Theme`, `SoftBackdrop`, `ProfileEditScreen`, `SettingsScreen`):**
  - Add a per-profile **AliTheme** with a TV-comfortable deep pink palette and prominent seamless pink leopard print across screen backgrounds, baked backdrop scrims, focus rings, navigation bar trim, buttons, and a new pink leopard profile avatar.
  - Add theme selection in **Edit Profile** (with instant live preview) and in **Settings → Home → Theme**, switching themes reactively per profile without restarting the app while keeping the video player canvas pure black.

## [1.0.74] - 2026-12-08

### Added

- **Local IMDb ratings across all screens (`ImdbRatingIndex`, `ImdbIdStore`, `ImdbRatingRepositoryImpl`, `ImdbRatingsSyncWorker`, `ImdbRatingBadge`, `PosterCard`, `ContinueCard`, `UpNextCard`, `DetailsScreen`, `Billboard`, `HomeScreen`, `CalendarDayPanel`):**
  - Download IMDb's public `title.ratings.tsv.gz` dataset in the background into a compact local binary index (`filesDir/imdb/ratings.bin`, daily conditional refresh) paired with a persistent `tmdbId → imdbId` cache (`cacheDir/tmdb_imdb_ids.json`).
  - Display official IMDb scores and badges across Details (with compact vote count), Billboard, Home Hero, Calendar, Continue Watching, Up Next, and all poster cards/grids (Home, My List, Search, Categories, Recommendations, Person), resolving unseen titles on demand with bounded concurrency.
- **Configurable source sorting & filtering (`SourceSortConfig`, `PrioritizeSourcesUseCase`, `SettingsRepositoryImpl`, `SettingsScreen`, `DetailsScreen`):**
  - Add configurable automatic playback priority in Settings: reorderable criteria (`Language`, `Cached`, `Quality`, `HDR`, `Size`, `Seeds`) with per-criterion preferences for language (`Profile` / `Spanish` / `Original`), target quality (`Max 4K` / `1080p` / `720p`), and file size (`Largest` / `Smallest`).
  - Expand the Details source picker panel with `Quality ↓` and `Language (ES)` sort modes alongside quick filter chips for resolution (`4K` / `1080p` / `720p` / `SD`) and audio language (`ES`, `Dual / Multi`).

## [1.0.73] - 2026-12-07

### Fixed

- **Live subtitle editor preview (`PlayerSubtitleEditor`):** remove the extra sample subtitle overlay while adjusting subtitle styling during playback so it no longer overlaps the video's active subtitles.
- **Spain Spanish titles vs Latin American logos (`TmdbDto`, `TmdbMappers`, `CatalogRepositoryImpl`, `HomeExtrasSource`):** inspect regional `es-ES` vs other `es-*` TMDB translations and fall back to the Spain Spanish text title (or English logo when Spain keeps the English title) whenever TMDB's ambiguous `es` logos could display the wrong regional title.

### Improved

- **Directors/creators in Cast and chronological filmography (`TmdbDto`, `TmdbMappers`, `CatalogRepositoryImpl`, `data.xml`):** show movie directors and TV creators at the start of the Cast row (merging roles without duplicate IDs when they also act), include directing/creating `crew` credits in person filmographies, filter out Talk/News/Self noise, apply poster and age-limit filtering, raise the cap to 200 items, and sort filmographies chronologically by release date descending.

## [1.0.72] - 2026-12-06

### Improved

- **Movie and TV search relevance (`TmdbApi`, `CatalogRepositoryImpl`, `SearchRanking`, `SearchViewModel`):** query `/search/movie` and `/search/tv` in parallel instead of `/search/multi` (so actors/crew no longer crowd out results), rank results by title relevance across both localized and original titles (ignoring accents and optional leading articles) weighted by vote count and popularity, and keep previous results visible during the 300 ms incremental typing debounce.

## [1.0.71] - 2026-12-06

### Improved

- **3-mode PCM audio enhancement (`AudioEnhancementProcessor`, `SmartPassthroughAudioSink`, `Media3Factory`, `SettingsScreen`, `PlayerTracks`, `PlayerViewModel`):** replace the legacy Android equalizer toggle with **Original**, **Dialogue**, and **Night mode** presets per profile (migrating legacy `dialogueBoost = true` to `Dialogue`), adding 5.1/7.1→2.0 center-focused downmix, dynamic range compression with makeup gain, soft limiting, automatic local PCM decoding when a device decoder is available, and live switching from the in-player Tracks panel.

## [1.0.70] - 2026-12-06

### Improved

- **Active audio and explicit dynamic-range badges in player (`AudioFormatInspector`, `VideoFormatInspector`, `PlaybackMediaBadges`, `PlayerViewModel`, `PlayerScreen`):** display the active audio track format and channels (e.g. `DD+ Atmos 5.1`, `TrueHD 7.1`, `AAC 2.0`) to the left of the video bitrate, show `SDR` explicitly instead of omitting it, and distinguish Dolby Vision Profile 7 base-layer fallback as `DV → HDR10`.

## [1.0.69] - 2026-12-05

### Fixed

- **Widescreen resolution badge in player (`VideoFormatInspector`):** classify `1440p`, `1080p`, and `720p` using both video width and height (matching `4K`) so cropped CinemaScope/letterboxed movies such as `1920×800` report `1080p` instead of `720p`.

## [1.0.68] - 2026-12-04

### Changed

- **Restore TMDB ratings (`DetailsScreen`, `CatalogRepositoryImpl`, `HomeExtrasSource`):** revert the experimental IMDb dataset integration from `1.0.67` back to `1.0.66` behavior and clean up the local IMDb index and scheduled sync work on upgrade.

## [1.0.66] - 2026-12-03

### Improved

- **TV menu navigation, focus restoration, and Back-button handling:**
  - **Top navigation bar (`TopNavBar`, `MainScreen`):** stop switching active tabs just by moving focus horizontally across pills or over Search toward Settings; switch tabs and enter content on OK or Down, return from secondary tabs to Home on Back before prompting to exit, and restore focus to the top navigation bar when cancelling the exit dialog.
  - **Consistent Back handling across loading/modal states (`BottomActionDialog`, `CategoryScreen`, `DetailsScreen`, `PersonScreen`, `SettingsScreen`, `AddonsScreen`, `SetupScreen`, `PhoneConfigScreen`, `ProfilePickerScreen`):** pair `BackHandler` with `onBackKey` and trap D-pad focus inside modal overlays (`BottomActionDialog`, `SourcesPanel`, `OverviewDialog`, `TracksPanel`, `LiveChannelListOverlay`, `KeyEditorDialog`, `AddonEditorDialog`) so Back never falls through to the underlying screen when loading or unfocused.
  - **Guard navigation transitions (`AppNavHost`):** apply `entry.isVisible()` and `launchSingleTop` consistently so rapid double-Back or double-OK presses cannot double-pop or stack duplicate destinations.
  - **Context-aware focus restoration (`HomeScreen`, `MyListScreen`, `EpisodeCenterScreen`, `LiveTvScreen`, `SearchScreen`, `DetailsScreen`, `PersonScreen`, `SettingsScreen`, `AddonsScreen`):** return focus to the card, chip, row, actor, episode, or settings entry that opened a menu or subscreen instead of jumping back to the top, qualify `EpisodeCenterScreen` focus requesters by section, and unify `PlayerScreen` Back handling (hiding visible VOD playback controls before exiting).

## [1.0.65] - 2026-12-01

### Improved

- **Instant uncached-source skip for AllDebrid (`AllDebridRepositoryImpl`, `ResolveStreamUseCase`):** use the `ready` flag returned by `v4/magnet/upload` to discard and delete uncached magnets immediately instead of waiting for the 6-second polling timeout before trying the next source.

## [1.0.64] - 2026-12-01

### Fixed

- **AllDebrid magnet playback (`AllDebridApi`, `DebridService`, `CatalogRepositoryImpl`, `SettingsScreen`):**
  - Handle single-object, array, and ID-keyed map formats for `data.magnets` in `v4.1/magnet/status` responses so direct magnet resolution no longer fails with a JSON decoding error.
  - Make `AllDebridUnlockDto.link` default to empty when omitted in `v4/link/unlock` responses.
  - Route `AllDebrid` Torrentio/Peerflix magnets directly from the TV (same as Real-Debrid) instead of sending the API key through external Torrentio servers, avoiding AllDebrid datacenter IP blocks.

## [1.0.63] - 2026-12-01

### Improved

- **Full synopsis modal on Details (`DetailsScreen`):** expand the preview to 3 lines on series and 4 on movies, show a focusable "Read more" / "Leer más" indicator whenever the overview overflows, and open a scrollable full-synopsis dialog (`OverviewDialog`) with D-pad Up/Down scrolling and proper Back/focus restoration.
- **Subtle animated card focus zoom (`TvFocus`, `PosterCard`, `UpNextCard`, `LiveTvScreen`, `DetailsScreen`):** add a shared `rememberCardFocusScale` (`1.05x`, `150 ms` `FastOutSlowInEasing`) applied inside `graphicsLayer` across poster, Continue Watching, Up Next, Live TV, episode, and cast cards without per-frame recompositions, snapping immediately in Lightweight UI mode.

## [1.0.62] - 2026-11-30

### Added

- **File name and real video bitrate in player overlay (`PlayerScreen`, `PlayerViewModel`, `Media3Factory`, `Dav1dVideoRenderer`, `PlaybackMediaBadges`, `PlaybackTelemetry`):**
  - Display the active VOD file name under the title in the playback controls overlay (resolved from source metadata, decoded stream URL preserving `+`, or source release title; hidden on Live TV).
  - Measure real video bitrate in bps over a 3-second media-time sliding window directly from compressed video frames queued to both hardware (`MediaCodecVideoRenderer`) and software (`Dav1dVideoRenderer`) decoders, falling back to `Format` bitrate metadata when available, and display it as a live badge (`Mbps`/`kbps`) only while the controls overlay is visible.

## [1.0.61] - 2026-11-29

### Improved

- **Playback buffering & stall recovery (`PlaybackPolicy`, `Media3Factory`, `StreamingLoadErrorHandlingPolicy`, `PlayerViewModel`):**
  - Allocate 100% of the playback byte buffer budget to forward buffering (`backBufferMs = 0`), raise the constrained-device cap from `40 MiB` (`40 s`) to `56 MiB` (`50 s`), and cut post-rebuffer resume thresholds to `3 s` (`CONSTRAINED`) / `4 s` (`FULL`) and initial playback threshold to `2.5 s`.
  - Add a dedicated streaming `OkHttpClient` (`8 s` connect timeout, `12 s` read timeout, `retryOnConnectionFailure = true`) and `StreamingLoadErrorHandlingPolicy` (5 transient retries with a `3 s` backoff cap, failing fast on permanent 4xx errors so source failover acts immediately).
  - Increase player-level automatic recovery retries from 1 to 2 before failing playback.
- **Discrete buffering indicator (`PlayerScreen`):** show a centered translucent loading spinner after `400 ms` in `Player.STATE_BUFFERING` so mid-playback rebuffering no longer looks like a frozen frame.

## [1.0.60] - 2026-11-29

### Changed

- **New Episodes row placement (`HomeViewModel`):** remove the *New Episodes* row from the Home (`ALL`) tab while keeping it in the Series (`TV`) tab.

## [1.0.58] - 2026-11-29

### Added

- **Device audio codec detection & source ranking (`DeviceCapabilityDetector`, `PrioritizeSourcesUseCase`, `AudioCodec`):** detect supported audio decoders and HDMI passthrough formats via `MediaCodecList` and `AudioCapabilities`, and demote releases whose advertised audio codecs (such as TrueHD or DTS-HD MA without fallback tracks) are unsupported on the current device.
- **Unsupported audio failover (`SourceFailoverController`, `PlayerViewModel`):** automatically switch to the next queued source when a file opens with no supported audio tracks, show a notice if no fallback remains, and require at least one supported audio track before *Spanish-only* `acceptUntagged` accepts a source by release title.
- **Unsupported audio tracks in Tracks panel (`PlayerTracks`):** display unsupported audio tracks labeled as unsupported (`no compatible`) and disabled instead of hiding them behind "No audio tracks", while placing initial focus on a valid selectable track.

### Fixed

- **Details return focus (`DetailsScreen`):** re-request focus on the primary Play/Resume button with retry on `ON_RESUME` after exiting playback so movie Details screens do not drop focus onto the cast row.

## [1.0.57] - 2026-11-28

### Fixed

- **Live TV M3U playlist dialog (`LiveTvScreen`):** render `M3uPlaylistDialog` in a modal `Dialog` that traps D-pad focus, handles `Back`/`Escape` and system back presses directly from both the URL field and dialog buttons, and closes cleanly when confirming IME Done with an empty field.

## [1.0.56] - 2026-11-28

### Fixed

- **Kids profile age-limit cover filtering (`CatalogRepositoryImpl`, `HomeExtrasSource`, `AgeRatings`):** enforce `profile.ageLimit` across featured billboards, Home/Movies/TV/Documentaries rows, category rows, trending, search, recommendations, and item/airing lookups so age-prohibited or unrated covers never appear in age-restricted kids profiles, tighten TMDB discover `certification.lte` to `G` below age 7, and key featured/home/recommendation caches by `ageLimit`.

## [1.0.55] - 2026-11-28

### Added

- **Documentaries section (`NavTab.DOCUMENTARIES`, `HomeFilter.DOCUMENTARIES`):** added a dedicated *Documentaries* (*Documentales*) top-bar section for both adult and kids profiles, with its own featured billboard and curated rows (Top 10, documentary movies, docuseries, true crime, history & society, music & culture, recent, acclaimed, plus age-filtered kids and family documentary rows).

## [1.0.54] - 2026-11-28

### Improved

- **Episode Center candidate filtering (`NewEpisodes`):** require either a watched episode or at least 30 seconds of watch progress (`WatchProgress.MIN_RESUME_MS`) before adding a show from history to Episode Center, preventing brief failed-stream or test plays from polluting the list.
- **Source picker marquee (`DetailsScreen`):** scroll long release names with `basicMarquee` while a source row is focused instead of truncating them with an ellipsis.

## [1.0.53] - 2026-11-23

### Changed

- Reverted the 1.0.52 Fire TV / Chromecast profile and video scaling changes to restore 1.0.51 performance and behavior.

## [1.0.52] - 2026-11-23

### Fixed

- **Video format scaling on Fire OS & Android TV (`VideoFitContainer`, `VideoFit`):** replaced `SurfaceView` view-transform `scaleX`/`scaleY` (ignored or clipped by Fire OS and several TV compositors) with real centered layout-bound resizing while keeping embedded subtitle padding inside the visible viewport.
- **Fast letterbox detection (`LetterboxDetector`):** switched from opening a second hardware `MediaCodec` + remote HTTP seeks to `PixelCopy` on the active `SurfaceView` with a predictable `4:3` (`1.333x`) fallback for 16:9 letterboxed frames when measurement is unavailable (e.g., DRM or Dolby Vision), tracked media transitions reactively, and reduced `TracksPanel` backdrop opacity to `0.72` so format changes are visible live.

### Added

- **Per-device optimization profiles (`DeviceProfile`, `PlaybackPolicy`):** added `ULTRA_CONSTRAINED`, `CONSTRAINED`, and `FULL` tiers for Amazon Fire TV (`AFT*` / `Amazon` 1–2 GB) and Chromecast with Google TV (HD `boreal` / 4K `sabrina`), using physical RAM (`ActivityManager.MemoryInfo.totalMem`) so `largeHeap` no longer triggers full-profile buffers or seek thumbnails on 1–2 GB sticks.
- **Platform-specific optimizations:** capped Coil disk cache by available storage (20% of free space, 32 MiB floor), disabled Android TV Watch Next channel/program syncing on Fire OS, shortened Fire TV display-mode switch timeout to `1.5 s`, and halved seek-thumbnail memory cache (`12 MiB`) on constrained devices.

## [1.0.51] - 2026-11-22

### Added

- **HDR priority setting (`HdrPreference`):** added *Automatic*, *Prefer SDR*, and *Ignore* options in *Settings → Sources & exclusions* so devices with HDR disabled can prefer SDR without hiding HDR-only releases.
- **Manual sort chip in Sources panel:** cycle between *Recommended*, *Size ↓*, *Size ↑*, and *Seeds ↓* directly from the source list header without affecting autoplay.

### Changed

- **Predictable base source sorting (`PrioritizeSourcesUseCase`):** removed the `languages.isNotEmpty()` boost, moved resolution (`quality.rank`) ahead of HDR, fixed `AUTOMATIC` HDR ranking when a display reports no HDR support, distinguished confirmed cached (`isCached`) and direct sources from unconfirmed `resolveUrl` links, and ordered cached sources by size before seeders.
- **Dual Castellano + VO & Latino audio detection (`SpanishAudio`):** ranked *Dual Castellano + VO* ahead of *Castellano* and *VO*, stopped bare `Dual` from scoring as Spanish, ensured explicit Latino indicators (including `es-la` and expanded Latin American country flags) rank below VO even when addons attach a Spain flag, and preserved focus/scroll position in `SourcesPanel` when slower providers finish loading.

## [1.0.50] - 2026-11-22

### Added

- **Per-profile & per-title track memory (`TrackMemoryRepository`):** manual audio and subtitle selections (including explicit subtitles off) are remembered per profile and title and reapplied automatically on subsequent episodes.
- **Aspect ratio modes (`VideoFit`) with hardcoded black-bar detection (`LetterboxDetector`):** cycle between *Original*, *Zoom (no bars)*, and *Stretch* from the player's track panel, including automatic detection and scaling for 2.39:1 letterbox bars baked into 16:9 remuxes.
- **Live subtitle appearance editor (`LiveSubtitleEditor`):** opening *Subtitles → Subtitle appearance* in the player now pauses playback and previews a live subtitle cue while adjusting size, bottom margin, text/background/outline colors, embedded style override, and reset.
- **Smart source failover by similarity (`SourceSimilarity`) & auto-switch toggle:** when a manually selected source fails and auto-switch is enabled, failover picks the closest source by language, resolution, HDR, audio codec, video codec, and size, showing a notice with the fallback source; disabling *Auto-switch if picked source fails* in Settings returns directly to the source list with the failure reason.
- **Persistent Home disk cache (`HomeDiskCache`):** stores the latest Home rows and featured billboard on disk for instant cold-start rendering with stale-while-revalidate background updates and offline fallback.
- **Real Home row pagination up to 100 items:** TMDB catalog rows fetch multiple pages and Trakt *Recommended for you* requests up to the configured *Items per home row* limit, reloading Home automatically when the setting changes.

## [1.0.48] - 2026-11-21

### Added

- **Watch history tab in My List:** added a *History* filter in `MyListScreen` and `MyListViewModel` showing watched movies and shows (grouped per show with the latest watched episode badge `S#:E#` / `T#:E#`), sortable by recent or A–Z.
- **Per-item and full history removal synced with Trakt:** long-pressing a title in History lets you remove it from watch history (`removeFromHistory`), and a *Clear history* control with confirmation clears all watched entries locally and on Trakt (`clearHistory` via `trakt.setWatched(..., watched = false)`), while leaving in-progress resume entries untouched.

## [1.0.47] - 2026-11-21

### Changed

- **Consistent D-pad focus and entry across all sections:** added deterministic `onEnter` focus targets in `HomeScreen` (`ROWS` restores the active card), `LiveTvScreen`, `MyListScreen`, `EpisodeCenterScreen`, `CalendarScreen`, and `SearchScreen` so pressing Down/OK from `TopNavBar` never drops focus onto secondary corner controls; `TopNavBar` now switches to Search on focus while keeping focus on the bar until confirmed; `Up` from `CalendarScreen`'s month bar or top poster row exits cleanly to `TopNavBar` (`CalendarFocusResult.ExitTop`), and `Back` from `HomeScreen` rows returns to the top and focuses `TopNavBar`.
- **Differentiated Home vs. Movies billboards and catalog rows:** split `HomeExtrasSource` featured curation so `HomeFilter.MOVIES` draws from theater/movie endpoints (`nowPlayingMovies`, `trendingMovies`, `topRatedMovies`) and excludes titles already featured on `HomeFilter.ALL`; reshaped `HomeFilter.ALL` rows into cross-media discovery (*Trending today* Top 10, *New releases*, mixed genre rows) while keeping `HomeFilter.MOVIES` focused on cinema (*Now in theaters*, *Top 10 movies this week*, *Classic movies*, and film genres).

### Added

- **Contextual "Because you watched …" rows:** added non-blocking `because_watched_*` recommendation rows in `HomeViewModel` powered by `catalogRepository.getRecommendations` from recent watch history and My List seeds, filtering out already-watched titles.

## [1.0.45] - 2026-11-21

### Changed

- **Switch sections on top nav focus:** moving across section pills in `TopNavBar` now displays each section immediately without requiring OK, while pressing OK or Down enters the section's content.
- **Consistent top nav focus across all tabs:** unified `MainScreen` onto a single persistent `TopNavBar` instance so switching to Live TV, Episodes, Calendar, or My List no longer unmounts the bar or steals focus, and guarded initial focus restoration in `LiveTvScreen`, `CalendarScreen`, and `MyListScreen` with `preferNavFocus`.

## [1.0.44] - 2026-11-21

### Changed

- **Back from Home rows focuses top navigation bar:** removed the `CatalogFeed` Back override so pressing Back while browsing rows bubbles up to `MainScreen`, revealing and focusing `TopNavBar` instead of jumping back to the featured hero (pressing Up from the first row still returns to the hero).

## [1.0.43] - 2026-11-21

### Changed

- **Land on the main featured hero on startup:** `initialHomeZone` now opens on the featured hero billboard when featured content is available instead of jumping straight into Continue Watching.
- **Fluid entrance scroll into Home sections:** sized the billboard to leave the first catalog row peeking at the bottom (`84.dp`), baked the featured slide scrims into the backdrop bitmap via `ScrimmedBackdropImage`, kept `HeroBackdrop` precomposed behind the billboard, and enabled synchronous focus transfer between the hero and row 0.
- **More compact row cards with `CardImage`:** reduced `PosterWidth` from `136.dp` to `120.dp` (and `PosterCaptionHeight` to `44.dp`), reduced `ContinueCardWidth` and `UpNextCardWidth` from `240.dp` to `208.dp`, and switched `ContinueCard` and `UpNextCard` from `AsyncImage` to `CardImage`.

### Removed

- **Home category chips:** removed the category chip bar from the Home billboard (and its profile toggle in `ProfileEditScreen`) so navigation moves directly from the hero into the catalog sections.

## [1.0.42] - 2026-11-21

### Changed

- **Native Android update installer UI:** switched self-updates from `PackageInstaller.Session` to `FileProvider` + `Intent.ACTION_VIEW` so Fire TV / Android TV keeps the native installation dialog open until completion and shows the native **Done** / **Open** buttons.
- **Automatic cleanup of cached update APKs:** deletes downloaded update APKs from `cacheDir/updates` upon `MY_PACKAGE_REPLACED` and when checking up-to-date versions.

## [1.0.41] - 2026-11-21

### Changed

- **Horizontal top navigation bar (`TopNavBar`):** replaced the left navigation rail and its translucent scrim with a clean horizontal top bar (profile switcher on the left, section pills in the center, Search and Settings on the right). On Home/Movies/TV it hides automatically when scrolling down into catalog rows, and on secondary tabs it sits cleanly above the content, freeing 100% of horizontal screen width.

## [1.0.40] - 2026-11-21

### Added

- **Import custom M3U playlist URL in Live TV:** added an **Import M3U** / **M3U playlist** action in the Live TV header that lets users configure, validate, and remove their own HTTP/HTTPS M3U/M3U8 playlist URL, automatically grouping channels by `group-title` alongside RTVE.

### Removed

- **Built-in third-party TDT and FAST feeds:** removed the hardcoded TDTChannels and FAST (Samsung TV Plus, Pluto TV, Plex TV) playlists so only RTVE is included out of the box.

## [1.0.39] - 2026-11-20

### Changed

- **Deprioritize Latino-only sources:** `SpanishAudio.score` now detects Latino/Latam/es-419/es-MX releases before generic Spanish/Dual keywords (unless Castellano or `ES` is also present), ranking Latino-only links below Castellano and English/VOSE instead of at the top.
- **Prefer Castilian Spanish (`es-ES`) audio tracks in ExoPlayer:** updated preferred audio languages to `es-ES` first and automatically pick the Castilian/European Spanish audio track over Latin American tracks when a file contains multiple Spanish tracks.

## [1.0.38] - 2026-11-20

### Changed

- **Try all eligible sources on playback failover:** removed the 8-attempt cap in `SourceFailoverController` and the 30-source queue cap in `DetailsViewModel` so playback keeps trying all available sources until one works (cancellable anytime with Back).
- **Trust filename ranking for Spanish-first profiles:** skipped mid-playback audio track probing and automatic source switching when **Spanish only** is off, relying on filename-based prioritization and ExoPlayer's preferred Spanish audio language selection (while keeping strict audio verification active for **Spanish only** profiles).

## [1.0.37] - 2026-11-20

### Fixed

- **Source selector badge legibility on focus:** adapted `SourceMediaBadges` (`4K`, `1080p`, `DV`, `HDR`, `HEVC`, `Atmos`, `CPU`) to use high-contrast dark text, icons, and borders when a source row is focused on its white highlight background.
- **Spanish audio filtering & untagged tracks:** disabling Kids mode in Profile Edit now clears `spanishOnlySources` instead of leaving it stuck on; **Spanish first** now appears ahead of **Spanish only**; **Show all** in the source picker now also reveals non-Spanish sources for manual selection; and Spanish-only verification no longer rejects untagged (`und`) audio tracks when the release explicitly advertises Castellano.

## [1.0.36] - 2026-11-20

### Added

- **FAST Live TV channels (Samsung TV Plus, Pluto TV, Plex TV):** integrated public Spanish FAST M3U playlists alongside RTVE and TDT, parsed concurrently with per-feed fault tolerance, ETag caching, cross-provider fallback URLs, and unified thematic sections (**Cine**, **Series**, **Entretenimiento**, **Documentales y Crimen**, **Deportes**, **Noticias**, **Infantil y Anime**, **Música**, and **Plex TV**).
- **Live TV section channel counts:** added subtle channel count badges next to every Live TV section header.

### Changed

- **Restored full TDT live directory:** removed the 1.0.35 channel caps and regional/international allowlists so all playable free-to-air channels from `tdtchannels.com` are available, organized into **TDT Nacionales**, **TDT Autonómicas**, and **TDT Internacionales**.

## [1.0.35] - 2026-11-20

### Changed

- **Curated Live TV TDT lineup:** narrowed the free-to-air TDT directory to three concise categories — **Nacionales** (up to 12), **Madrid** (up to 6), and **Internacionales** (up to 8 major channels) — keeping the entire Live TV lineup under 40 channels alongside RTVE.

## [1.0.34] - 2026-11-20

### Added

- **Free-to-air DTT (TDT) live TV directory:** integrated the public free-to-air Spanish & international TDT channel directory (linking directly to official broadcaster `m3u8` / `mpd` streams across national, regional, local, sports, news, children's, and thematic categories) alongside RTVE's live & 24/7 channels, with category filter chips in the Live TV tab.

### Fixed

- **Single-press `OK` in Live TV channel list:** opening the live action bar on `KeyUp` and removing the redundant `consumeInitialConfirmationKeyUp` guard from the channel list drawer ensures selecting a channel responds on the first `OK` press.

## [1.0.32] - 2026-11-20

### Fixed

- **Live TV overlapping audio / duplicate player sessions:** prevented `onStart()` from starting a second `ExoPlayer` before initial `start()`, always release any active player before creating a new one, stop playback immediately when leaving `PlayerScreen`, and ignore stale callbacks from replaced players.

## [1.0.31] - 2026-11-20

### Changed

- **Live TV quick bar (`OK`):** removed the Pause/Play button from the live zapping action bar and focused the Channels button first so pressing `OK` gives immediate access to the channel list.

## [1.0.30] - 2026-11-20

### Added

- **Live TV channel zapping:** press `▲` / `▼` (or hardware `CH+` / `CH-` keys) while watching Live TV to zap directly across playable channels with rapid-zap debouncing.
- **Live controls & channel drawer:** press `OK` during zapping playback to open the live action bar (Pause/Play, Channels list, Audio & subtitles, and Jump to live), or press `Guide` / `Channels` to jump directly via a side channel list drawer.
- **Last channel focus restore:** returning from the Live TV player restores focus and scroll position onto the channel you zapped to.

## [1.0.29] - 2026-11-20

### Added

- **Live TV (RTVE):** added a dedicated Live TV tab in the navigation rail with RTVE's live channels, active live events, and 24/7 thematic channels, loaded lazily when the tab is opened and hidden on Kids profiles.
- **Live playback & Widevine DRM:** added Media3 HLS, DASH, and on-demand Widevine DRM support with automatic non-DRM fallback, live-edge joining, DVR seek controls with jump-to-live (`▲`), and original-version / audio-description track labels.

### Improved

- **Navigation rail layout:** tightened vertical rail spacing and item height so all tabs, profile switcher, and Settings fit comfortably on 1080p TV screens.

## [1.0.28] - 2026-11-20

### Improved

- **Continuous Home vertical scrolling:** unified the Home billboard, category chips, and catalog rows into a single vertical scroll so moving down from the featured banner and categories transitions smoothly into the rows and compact header instead of jumping between separate views.

## [1.0.27] - 2026-11-20

### Changed

- **Panoramic 16:9 TV banner:** redesigned the TV launcher banner with a widescreen horizontal OpenReel mark and wordmark across all densities (`mdpi` through `xxxhdpi`) plus a `1280×720` Fire TV master asset.
- **Fire TV / Leanback launcher metadata:** declared `android:banner` and `android:logo` on both the application and `MainActivity` for better compatibility across TV launchers.

## [1.0.26] - 2026-11-20

### Changed

- **Complete OpenReel branding:** replaced the remaining internal themes, string resource IDs, Gradle project name, documentation, and screenshots with OpenReel branding.
- **New OpenReel artwork:** updated the app logo, Android TV banner, launcher icons, and phone configuration logo with a dedicated minimalist OpenReel mark.
- **Profile PIN hash prefix:** updated the PIN hash salt prefix to `openreel-pin:` (existing profile PINs need to be configured again).

## [1.0.25] - 2026-11-15

### Changed

- **OpenReel branding:** updated app name, artwork, and configuration to OpenReel while keeping `com.shieldstream.tv` compatibility.
- **Self-update repository:** pointed release checks and `OpenReel.apk` updates to `davidp1980/openreel`.

## [1.0.24] - 2026-11-14

### Added

- **Kids age limits:** Details shows TMDB age ratings, and Kids profiles can allow only all-ages titles or titles rated up to 7, 12, or 16. Blocked and unrated titles cannot start playback when a limit is set.
- **Profile restrictions and source size controls:** Kids profiles get a simpler catalog without actor pages or the Calendar. Profiles can override the interface and catalog language, and sources can be limited to 1, 2, 4, 8, or 20 GB.
- **Dialogue boost:** a per-profile Playback setting lifts speech frequencies and slightly reduces bass on supported decoded-audio outputs.

### Improved

- **Kids navigation:** the Settings icon no longer appears in the navigation rail for Kids profiles.

### Fixed

- **Profile language changes:** profile edits and selections are saved before an interface-language change restarts the app.

## [1.0.23] - 2026-11-14

### Added

- **More like this:** Details shows a rail of similar titles below the cast. It loads when you scroll to it, and Back returns focus to the title you opened.
- **Episode center actions:** hold OK on an episode in the episode center to mark it watched or unwatched, add the show to or remove it from My List, or dismiss it.

### Improved

- **Smoother Details scrolling:** moving up and down on Details renders more than twice as fast on low-power boxes such as the Nokia Streaming Box 8010 (median frame 48 → 20 ms).
- **Calendar ratings:** release ratings account for vote count, so titles with a handful of early votes no longer outrank established releases in rating filters.
- **Next episode:** the next-episode prompt during the credits always appears, and OK plays it. The episode starts automatically only when autoplay is enabled. The separate next-episode control in the playback controls was removed.

## [1.0.22] - 2026-11-12

### Added

- **Calendar:** a new tab shows your shows' episodes and the best-rated new movies and series by date. Select a day to see its posters, filter releases by rating (Any, 7+, 8+, 9+), and press OK to open Details.
- **Provider filters:** filter the source panel with All providers and individual provider chips. Provider names and audio-codec badges now appear on each source row.
- **Cast and actor pages:** Details shows the cast; select an actor to see their biography and filmography, and hold OK on a title there to add it to or remove it from My List.
- **Stremio My List import:** import missing movies and shows from the Trakt personal list in the profile editor. Existing entries stay unchanged.
- **Next episode in the player:** the playback controls show the next episode; press Up to focus it.
- **Release dates:** posters show the full release date instead of only the year.

### Improved

- **Smoother Home scrolling:** row navigation renders about twice as fast on low-power boxes such as the Nokia Streaming Box 8010.
- **My List loading:** saved catalog details are reused after a restart, so My List shows cached items at once. Under the Recent sort the first items appear before the rest of the list loads; other sorts no longer reshuffle when it finishes. Home's My list row shows its first 12 items sooner.
- **Faster poster grids:** My List and Home rows scroll more smoothly on low-power boxes, and posters already in memory appear in the first frame.
- **Fewer TMDB requests:** each show's details are downloaded once, and Hide completed no longer downloads the seasons of shows whose latest episode is unwatched.
- **Global source ranking:** sources from every provider share one ranked list. Language preferences and playback availability take priority, followed by decoding support, HDR, quality, seeders, and size.
- **Availability tiers:** cached and direct sources stay preferred, while non-cached torrents with zero seeds drop below seeded sources and sources with unknown seeder counts.
- **Source controls:** removed the redundant Spanish-only toggle; the profile preference still applies automatically.

### Fixed

- Keep focus on the first ranked source when opening the panel, changing providers, or receiving a new top-ranked result.
- On an actor page, pressing Up from the first row of the filmography scrolls back to the biography.

## [1.0.21] - 2026-11-11

### Added

- **My List item actions:** hold OK on a My List poster, either on Home or the full My List screen, to open Details, remove the item, or cancel.
- **Consistent action menus:** Continue Watching, Up Next, episodes, addons, and exit confirmation now use the same compact bottom action menu.

### Improved

- **Home catalog:** removed the redundant Trending today row from the All tab and corrected the Top 10 labels to describe their weekly TMDB data.
- **TV focus:** made initial focus and focus restoration more reliable when opening menus, switching views, or removing items.

### Fixed

- Prevent the OK release that opens a long-press menu from accidentally triggering its focused action.
- Preserve a useful focus destination after removing an item from My List.

## [1.0.20] - 2026-11-11

### Fixed

- **Missing logo:** the logo assets shipped in 1.0.19 were opaque near-black tiles, so they disappeared against the dark backgrounds of the phone configuration page, the setup screens and the profile picker. They are now transparent, so the mark shows wherever it is drawn.

## [1.0.19] - 2026-11-11

### Added

- **Per-episode watched state:** the Details action dock can now mark the selected episode as watched or unwatched, without playing it. Previously only a whole season could be toggled from the dock.
- **Episode options menu:** holding OK on an episode card opens a modal with Play episode, Mark as watched/unwatched, and Cancel. The hint under the episode row documents the gesture.

### Fixed

- Finishing a stream now always marks it watched, including sources whose container reports no duration.
- The Trakt badge on the profile picker is green instead of Trakt red, so a linked profile no longer reads as a warning.
- The mobile configuration page serves the current logo instead of the old mascot.

### Improved

- Updated the logo in the repository documentation to the current mark.

## [1.0.18] - 2026-11-10

### Added

- **Trakt ratings:** rate movies, overall shows, and selected episodes with a compact star picker.
- **Stremio addon manager:** add, replace, remove, and test multiple addons from Android TV or the mobile configuration page, with manifest-provided names and logos.
- **Compact action menus:** use the new bottom-dock style for Details actions and exit confirmation.

### Improved

- Show manifest URLs while typing in both addon editors.
- Preserve existing addon configuration and keep unchanged manifest values private during mobile updates.

### Fixed

- Restore D-pad focus after service-key validation errors.
- Always include the addon list in mobile configuration responses, including when it is empty.

## [1.0.17] - 2026-11-07

### Added

- **AllDebrid magnet playback:** use The Pirate Bay, Knaben, and Nyaa with AllDebrid. Upload magnets, check cached availability, select the requested movie or episode, and unlock the playback link directly.
- **Direct AllDebrid account validation:** verify API keys and premium status through AllDebrid instead of Torrentio.

### Improved

- Keep independent provider results available when another source provider fails.
- Wrap long service status messages without squeezing or truncating provider details.

## [1.0.16] - 2026-11-07

### Added

- **Android TV integration:** publish resumable movies and episodes to Play Next and a dedicated OpenReel Continue Watching channel, with profile-aware resume links and high-resolution landscape artwork.
- **Source exclusions:** filter sources by quality, video features, and advertised audio codecs. Use Show all in the source list for a temporary override.

### Improved

- Use the current OpenReel logo on profile, setup, and phone-configuration screens.
- Remove the redundant centered buffering indicator during playback.

## [1.0.15] - 2026-11-07

### Added

- **Navigation rail:** move the main destinations into a dedicated left rail for clearer TV navigation.
- **Backdrop controls:** optional soft backgrounds and high-resolution artwork settings for Home.

### Improved

- **App artwork:** new minimalist launcher icon and Android TV banner.
- **Profile avatars:** muted two-color gradients inspired by forest, sea, and other natural tones.
- **Visual consistency:** refined typography, icons, badges, cards, and surfaces across Home, Details, playback, setup, and Settings.
- **Home artwork:** centralized backdrop selection and added focused regression coverage.

### Fixed

- Preserve the selected source when resuming playback.

## [1.0.14] - 2026-11-06

### Improved

- **Monochrome look:** white is the only accent across Home, Details, the player, Settings, setup, and profiles. Red remains for new-episode badges and counts; colour is kept only for status, age ratings, ratings, and third-party brands.
- **Consistent shapes and surfaces:** one set of corner radii and neutral panels replaces the previous mix of radii and blue-tinted surfaces.
- **Top bar:** text tabs with a faint focus pill, an underline on the selected tab, and a round profile avatar.
- **Home billboard:** badge, title, details, a two-line synopsis, More info, and page dots in one left-aligned column.
- **Top 10 row:** reworked ranking numbers.
- **Source picker:** format, size, and languages on the main line; seeds and the release name on a dimmer second line. Long language lists are shortened, for example "EN/RU/IT +4".
- **Details:** season chips share one style, the watched count is easier to read, and episodes in progress show the remaining time.

### Fixed

- The player seek bar no longer shows as full before the video duration is known.

## [1.0.11] - 2026-11-05

### Added

- **App branding:** updated name and artwork throughout the app, Android TV launcher, setup, README, and release packages. Existing installations keep their application ID, profiles, preferences, and stored keys.
- **AllDebrid QR sign-in:** authorize AllDebrid from setup or Settings and save the returned API key automatically. Manual API-key entry remains available.
- **Guided phone setup:** complete first-run configuration in four steps—TMDB, debrid, optional SubDL, and language/audio/subtitles—with required-key validation and a final confirmation.
- **Phone configuration editor:** later, use Settings to edit service keys, source finders, and playback preferences from a phone or computer on the same local network. Sessions expire after 10 minutes and existing secrets stay hidden.

### Improved

- Use AllDebrid as the default debrid service for new installations.
- Updated release artifacts and self-update checks for the OpenReel repository and `OpenReel.apk` package.

### Fixed

- Restore D-pad navigation from the debrid API-key field back to the service selector.

## [1.0.10] - 2026-11-05

### Highlights

- **Automatic subtitle sync:** align downloaded subtitles with the dialogue track embedded in the video. The per-profile option is enabled by default and can be changed in Settings or during setup.
- **Clearer feedback:** a bilingual message shows when subtitle references are being read and synchronized.
- **Better playback on slower devices:** disabling synchronization skips demuxing but keeps automatic best-match subtitle downloads.

### Improved

- Select better reference tracks and dialogue cues, account for frame-rate differences, and require stronger matches before applying timing adjustments.
- Read fewer cues during startup and seek near the current playback position to reduce synchronization work.
- Support subtitle references in MKV, MP4, AVI, and MPEG-TS videos with bounded reads and consistent network handling.
- Choose matching disc parts more accurately, reject ambiguous multi-disc archives, and filter Portuguese releases mislabeled as Spanish.

### Fixed

- Keep the current subtitle and timing when a replacement cannot be synchronized.
- Prevent late searches, downloads, or synchronization results from affecting a different source or a playback session that has already ended.
- Report missing reference tracks immediately instead of downloading until timeout.
- Expanded regression coverage for subtitle synchronization, playback lifecycle, catalog handling, Home, and real MKV/MP4 media.

## [1.0.9] - 2026-11-05

### Added

- **Episode center:** browse recently released and upcoming episodes for up to 30 days, follow series from Details, dismiss releases individually, and see new-episode counts on posters and in the top navigation.
- **Episode notifications:** opt in per profile to checks every 12 hours for followed series. Watched and dismissed episodes are excluded, including progress synchronized from Trakt.
- **Continue Watching:** resume directly from the home row, with long-press actions for Details, Remove, and Cancel.
- **My List improvements:** sort by newest episodes, recently added, or title; hide completed series; and show new-episode badges.
- **Playback preferences in setup:** a fourth setup step configures interface language, preferred audio, and automatic subtitles. Language changes are deferred until setup finishes.
- **Per-profile subtitles:** prefer embedded Spanish or English subtitles, with automatic external-subtitle search when the selected language is unavailable.
- **Upcoming episode details and watched counters** on series pages.
- **Media-format badges:** inspect quality, HDR/Dolby Vision, video codecs, hardware/software decoding, audio formats, and subtitle formats in sources and playback.
- **Automatic device optimization:** adapt buffering, thumbnails, memory use, and source selection to detected device capabilities.

### Improved

- **TV performance:** lighter carousel transitions and focus animations, static full-screen artwork, bounded catalog concurrency, six-hour episode caches, and device-specific image caches and buffer defaults for the Nokia Streaming Box 8010.
- **Profiles:** expanded controls for avatars, kids mode, PIN protection, Trakt, Spanish-source preferences, and subtitle defaults.
- **Playback information:** clearer source status, Spanish-source filtering, and actual decoder information during playback.
- **Reliability tests:** added focused regression coverage for playback lifecycle, subtitles, notifications, season selection, Trakt concurrency, completion filtering, and setup preferences.

### Fixed

- Prevented stream resolution or player creation from starting playback after the activity stops, including duplicate players after a quick Home/return sequence.
- Preserved automatic and manual embedded-subtitle selection when recreating the player.
- Prevented changing seasons from reusing the previous season's episode or source list.
- Serialized Trakt token refreshes and scrobbles, prevented stale refresh failures from unlinking renewed accounts, and avoided repeatedly refreshing new 24-hour tokens.
- Kept episodes pending when notifications are disabled, posting fails, or the five-notification limit is reached instead of incorrectly marking them as delivered.
- Prevented series with failed season downloads from being incorrectly classified as completed and hidden from My List.
- Updated the setup completion summary to show the newly selected interface language before the deferred restart.
