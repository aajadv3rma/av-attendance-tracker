# Mochy Flow — Android Studio source

Independent Resso-inspired adaptation of [Mochy Music](https://github.com/realidkroo/Mochy-Music/tree/87696b28ebad5743a01f7d333387b81ed99a32bf) (base `87696b28ebad5743a01f7d333387b81ed99a32bf`). Modified 2026-12-13. GPL-3.0; see LICENSE, UPSTREAM.md and the notices in the source tree. Not an official Mochy or Resso release. The original Resso catalogue, accounts, public social network, models and backend are not included. No songs or service credentials are provided.

## Build a debug APK

1. Extract the ZIP. Open **MochyFlow** (the folder with `settings.gradle.kts`, not `app`) in Android Studio with Android Gradle Plugin 9.0 support. Use Gradle JDK **21** and the included Gradle 9.3.1 wrapper. Keep the folder path short on Windows.
2. In SDK Manager install **Android SDK Platform 37**, Android SDK Build-Tools, **NDK (Side by side) 27.0.12077973** and **CMake 3.22.1**. Use Show Package Details for exact versions. Allow several GB of free space and Internet access for dependency downloads. Android Studio normally writes `local.properties` with your SDK path. No signing secrets are needed for debug.
3. Sync Gradle. In Build Variants, choose **arm64FossDebug** for most recent Android phones, or **universalFossDebug** for a multi-ABI APK. Select `app` and Run on a connected phone, or choose Build APK(s). The debug install uses the upstream debug application ID; a differently signed Mochy debug installation may conflict. Back up your library before uninstalling anything.
4. Or run these in the project root:

```sh
# macOS / Linux
chmod +x gradlew
./gradlew :app:assembleArm64FossDebug
# Windows PowerShell
.\gradlew.bat :app:assembleArm64FossDebug
```

Use `:app:assembleUniversalFossDebug` for universal. Look under `app/build/outputs/apk/` for the `.apk` file. For distribution, use your own app ID, review service callbacks, sign with your own release key, and comply with GPL and provider terms. Do not install upstream updates expecting them to contain Flow.

## Listen

- Finish onboarding. Start with **Import music** or **Me** to set up a local library, or configure a compatible source under **… → Music sources**. Online catalogue, lyrics, visuals, authentication and streaming availability depend on the installed modules and their services. Some integrations require separate keys or accounts. Use only trusted modules and music you have permission to play.
- Tap **Play my mix**. If no candidates have loaded, play a track from **Discover** or Search, return to Music, and use **… → Start a new mix**. An existing queue is preserved when returning to Music. A single-track queue needs more songs before swiping works.
- Swipe up/down to change songs, tap the artwork to pause/resume, double-tap to like, and scrub with the slider. The lyric button toggles synchronized lines where available. The speech bubble opens **private** timestamped notes, not public comments. Share uses Mochy's share editor. **… → Choose a video vibe** links a muted local MP4 or WebM loop to this song; keep the file available. Otherwise the app tries supported animated cover providers and falls back to artwork.
- Discover retains the original Mochy browser and mini-player. Me opens the library. Android Back returns to Music from Discover. Long-press artwork for the mix menu, queue and settings.

## How recommendations work

The mix samples local files, downloads, library, likes, recent history and available home/discovery candidates. It filters hidden tracks and respects content settings. Likes (+4), unlikes (−4), 30 seconds of playback on the feed (+1), and early forward swipes before 12 seconds (−2) update local song and artist scores clamped to ±8. The ranker adds an artist weight, library-like bonus and randomized variation, avoids adjacent artists where possible, and reserves every fourth slot for unrated material when available. New pages are ranked as playback progresses; the visible queue isn't reshuffled. Offline mixes use one local batch. After the pool ends, further radio playback depends on Mochy's autoplay settings and providers. This is a heuristic, not the Resso model.

**… → Reset feed preferences** clears the new scores, not library likes, existing listening history, local clip links or notes. Pausing listening history stops new feed score writes. New code lives under `app/src/main/kotlin/com/mochyy/mochymusic/flow`. Integration changes are in NavigationBuilder, MainActivity, MusicService, CanvasArtworkPlayer and app labels.

## Verification

The independent ranker passed five standalone Kotlin checks. Modified Kotlin files passed syntax parsing. The full Android build and device playback are unverified: the packaging environment lacked an Android SDK and could not fetch Gradle. Run `./gradlew :app:testArm64FossDebugUnitTest --tests '*FlowRankerTest'` locally. On a device test a queue of 10+ tracks, swipes in both directions, automatic advance, notification skips, rotation, a video loop, lyrics, saved moments, and an offline local mix. Validate your chosen streaming source separately.
