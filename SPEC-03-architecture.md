# SPEC-03: Architecture

## 1. Overview

```mermaid
flowchart TB
  subgraph Phone
    UI[Compose screens] --> VM[ViewModels]
    VM --> Repo[StipsRepository]
    VM --> Session[SessionStore]
    Repo --> Api[StipsApi: OkHttp]
    Session --> Api
    Repo --> Cache[(Memory + last-seen files)]
    Repo --> Saved[(Saved questions)]
    UI --> Img[Coil image loader]
    Settings[(SettingsStore)] --> UI
  end
  Api -->|HTTPS| Stips[stips.co.il/api]
  Img -->|HTTPS| CDN[cdn.stips.co.il · images.unsplash.com]
```

No server of ours. Every request goes from the phone straight to Stips, like a browser.

## 2. Tech stack

Versions come from Google's CI-tested [compose-samples](https://github.com/android/compose-samples) catalog (`JetNews`, Nov 2026), whose `main` builds green (D-12).

| Part | Choice | Version |
|---|---|---|
| Build | Gradle (installed by CI, no wrapper yet) | 9.5.0 |
| Android Gradle Plugin | Built-in Kotlin (no `kotlin-android` plugin) | 9.3.1 |
| Kotlin + Compose compiler plugin | | 2.4.20 |
| JDK (CI) | Temurin | 17 |
| SDK | min 26 · target 36 · compile 37 | |
| Compose BOM | → Compose 1.12.1, Material 3 1.4.0, icons 1.7.8 | 2026.09.00 |
| Activity Compose | `enableEdgeToEdge`, back handling | 1.13.0 |
| Core KTX | | 1.19.0 |
| Lifecycle (ViewModel, runtime Compose) | | 2.11.0 |
| Navigation Compose | String routes | 2.10.1 |
| Coroutines | | 1.11.0 |
| kotlinx-serialization-json | `JsonElement` API only, no compiler plugin | 1.11.0 |
| OkHttp | HTTP/2, gzip, cookies | 4.12.0 |
| Coil (Compose) | Images, memory + disk cache | 2.7.0 |
| Glance (app widget, Material 3 colors) | The home-screen widget. It brings WorkManager 2.7.1 and Room 2.2.5, which start with every process | 1.2.0 |
| JUnit | Unit tests | 4.13.2 |

Signatures used from Navigation 2.10.1, Material 3 1.4.0 and Coil 2.7.0 were checked in their published source jars before writing code (playbook §4).

**Shrinking (R8):** release builds are shrunk but not obfuscated (`-dontobfuscate`, readable stack traces). AGP 9's R8 no longer keeps a class's default constructor for library rules written as `-keep class X`; WorkManager and Room write theirs that way, so `proguard-rules.pro` keeps those constructors and `gradle.properties` sets `android.r8.strictFullModeForKeepRules=false` (#7, D-55). CI's `tools/check_apk.py` fails the build if a class that a library creates by name (Room databases, WorkManager input mergers and workers, start-up initializers, Glance action callbacks) lost its constructor.

## 3. Packages (one module, `app`)

| Package | Contents |
|---|---|
| `…betterstips` | `StipsApp` (Application), `AppContainer` (manual dependency container), `MainActivity`, `SpecialAccounts` (badges and organizations' checks, edited by hand, v0.14) |
| `….data.api` | `StipsApi` (requests, envelope, errors, the `+` quirk), `ApiException` |
| `….data.parse` | `Parsers`: tolerant JSON → models (pure, unit-tested) |
| `….data.model` | `Question`, `Answer`, `Author`, `Channel`, `Conversation`, `ChatMessage`, `UserProfile`, `ProfilePage`, `ChartPoint`, `ThanksMessage`, `StipsNotification`, `UnreadCounts`, `FeedQuery`, `TagFeed` and `FeedOrder` (v0.23) |
| `….data` | `StipsRepository`, `SessionStore`, `SavedStore`, `SettingsStore`, `FeedCache`, `Timings`, `ImageLinkResolver` (an imgbb page's `og:image`, the picture as uploaded, since v0.26; its oEmbed answer, v0.14, when the page can't be read), `TagFeedStore` and `Announcements` (v0.23), `TagLists` and `FeedWarmer` (v0.24: the feeds' cache and its preloading), `SearchHistory` (v0.26: recent searches), `ChatDrafts` (v0.26: what's being written in each chat, per account, in `noBackupFilesDir/chat_drafts.json`; `putDraft`, `preview`, `encode` and `decode` are pure) |
| `….ui` | `AppRoot` (scaffold, bottom bar, nav host), `Routes` |
| `….ui.theme` | `Theme`, `SchemeGenerator` (pure), `Type` |
| `….ui.components` | Cover/monogram, avatar (with the online dot: `PresenceAvatar`), question row, states (empty, error, skeleton), linkified text, the image viewer (also for picture links; the full picture decoded at its size, up to 4096 px, v0.26), attached links (always the link, v0.26), text with voice notes right below their links (`TextWithVoiceNotes`, v0.26), special badges, `reveal` (the least scroll to show an item, v0.14); the viewer's ⋮ menu and `ImageSharing` (copy and share a picture from Coil's disk cache, v0.23) |
| `….ui.home`, `.question`, `.feed`, `.chats`, `.profile`, `.user`, `.notifications`, `.signin`, `.settings`, `.account`, `.updates`, `.feeds`, `.search` | Screens and their ViewModels (`.account`, v0.13: the block screen and the account's credibility helpers; `.updates`, v0.18: the update card and, since v0.23, the announcement dialog; `.feeds`, v0.23: the Feeds tab, the feed editor, adding a tag to a feed, Settings → Feeds, a shared feed; v0.24: the emoji picker; `.search`, v0.26: the search screen, the suggestion rows Home shares, and the results page in a WebView, `assets/search.html`) |
| `….notify` | `Notifier` (channels, posting, scheduling, status), `NotificationCheckJob` (JobScheduler, every 15 min) and `NotificationAlarmReceiver` (every few minutes while the phone is awake, v0.11); opt-in |
| `….widget` | The "Hot right now" widget: `HotWidget` (Glance UI), `HotWidgetReceiver`, `RefreshHotWidget` (⟳), `HotWidgetFeed` (its list and refresh rules). The chats widget: `ChatsWidget`, `ChatsWidgetReceiver`, `RefreshChatsWidget`, `ChatsWidgetFeed` (D-67) |
| `….diag` | `NetLog`: the in-memory network log (#3) |
| `….ui.ask`, `.penpals` | Asking a question; the pen-pals board |
| `….util` | Time parsing and relative formatting, answer validation and display order, Stips' caret replies (`ReplyRefs`), where notifications open (`JumpRules`), which notifications and chats reach the phone (`NotifyRules`, v0.11), links and deep links, launcher shortcut actions, HTML-to-text and HTML entities decoded once (`TextUtils.decodeEntities`, v0.12; the parsers' `text()` reads every field people wrote through it), Hebrew spans (pure); `ImagePrep` (profile photo: EXIF upright, square, JPEG); v0.14: `EmojiFilter`, `JumpScroll`, `ImageLinks`, `ThreadExport`, `BioPromo` (pure); v0.19: `ShareRules` (pure: shared text made plain, the five-chat limit, a forwarded message without its carets); v0.21: `AppLanguage` (the app's language, #32: Android's per-app language from 13, else kept here and applied by wrapping contexts; `choiceOf` is pure); v0.22: `FeedRules` (pure: the Unanswered category, #37: which questions it keeps, how many pages of New one load looks through, when it ends); v0.23: `PhotoRules` (pure: the crop circle's square, and the avatar's square on Stips' 300 px copy), `ImageFiles` (a picture's type from its first bytes), `AnnouncementRules` (pure: the announcements file, which to show) and `TagFeedRules` (pure: feeds' limits, storage, merging tags' pages, share links, the ready-made feeds); v0.24: `TagListRules` (pure: the feeds' cache: folding Stips' pages into kept lists, when each is due, waits for tags Stips fails on, Home's questions, the files) and `EmojiCatalog` (pure: the emoji picker's list); v0.26: `StipsSearch` (pure: the search engine, the page's address and its two calls, Google's click-counting step undone, the Search key in each way to start, recent searches) |
| `….crash` | Crash catcher |

## 4. UI layer

- **Single activity**, Compose only, edge-to-edge, `enableOnBackInvokedCallback` for predictive back.
- **Navigation Compose** with string routes: `home`, `chats`, `profile`, `question/{id}?focus=&count=&at=` (where a notification opens it, D-70), `user/{id}`, `notifications`, `hot`, `topic/{name}`, `conversation/{userId}?name=`, `mylist/{kind}`, `saved`, `signin`, `settings`, `settings/{page}`, and since v0.23 `feeds`. The start destination is the chosen start tab, read once per launch (D-61). Custom enter/exit and predictive-back transitions (SPEC-02 §4).
- **App-wide state through composition locals:** `LocalOpenProfile` (any name or avatar opens a profile), `LocalUnreadCounts` (badges), `LocalNow` (the ticking clock while *Count the seconds* is on, D-65) and `LocalTabReselects` (taps on the open tab; `ScrollToTopOnReselect` brings a tab's list to the top, v0.12, and calls its refresh, v0.13), provided by `AppRoot`, which polls `messages.count` every 10 s while the app is started and signed in (D-25, D-53).
- **Welcome:** `AppRoot` draws `WelcomeScreen` over the scaffold on a fresh install's first launch, until sign-in or *Continue as a guest* (D-61); the app below stays composed so links can open into it, and is hidden from accessibility meanwhile.
- **Deep links:** `MainActivity` turns its intent (launch or `onNewIntent`) into a pending `DeepLink` (question, profile, messages, one chat, or the Hot list) that `AppRoot` navigates to once. Stips links come in as the intent's data; launcher shortcuts (`res/xml/shortcuts.xml`, D-57) as its action, mapped by `Shortcuts.link`; the chats widget's rows as the private `…action.CHAT` with a `stipsplus://chat/<userId>?name=` address (unique per chat); a phone notification's question also carries where to open it (`…extra.FOCUS`, `FOCUS_COUNT`, `FOCUS_AT`, D-70). Opening Hot or Chats reports the matching shortcut as used (`ShortcutManagerCompat.reportShortcutUsed`).
- **ViewModels** expose `StateFlow<UiState>`; screens collect with `collectAsStateWithLifecycle`. Factories come from `AppContainer` (no DI framework).
- **Theme** reads `SettingsStore`: dynamic color → else a generated scheme from the accent; dark/light/system; pure black. A `ChannelTheme` wrapper re-themes a subtree with a channel's scheme.

## 5. Core subsystems

| Subsystem | How it works |
|---|---|
| `StipsApi` | Builds `name` + JSON params; replaces `+` with `~MODU_PLUS_SIGN~`; GET for reads, form POST for writes and sign-in; parses the envelope; maps failures to `ApiException(code, message)` (429 → `RATE_LIMITED`, 403 → `BLOCKED`, 5xx → `SERVER`); tags each request with its method name for the log; drops idle connections after a network error; runs on `Dispatchers.IO`. Each answer's `Date` header feeds `ServerClock` (D-65) |
| HTTP clients | **API: HTTP/2** on one connection (D-48), with the cookie jar and the site's Referer (D-49); 10 s connect / 20 s read / 30 s call timeouts. **Images (Coil): a separate client** (own connection pool, HTTP/2, no cookies). Both log through `NetLogListener`. A `ConnectivityManager` default-network callback logs changes and drops idle connections (D-36) |
| `RateGuard` | A request budget (40 at once, then 30 a minute) that automatic checks (Live, badges, an open chat, phone notifications, the widget) yield to (above 20 left), and preloading the feeds too (above 30, v0.24), and a pause with one try a minute when Stips refuses (D-46) |
| `BlockStore`, `AnonymousAnswers`, `SeenNotifications` | Local lists: hidden items/users (D-42), questions answered anonymously (D-43), the newest notification seen in the app per account, and since v0.17 the ones checks found new that the bell hasn't shown ("waiting", with their row; D-122) |
| Cookies | An in-memory `CookieJar` for the ASP session. Restarted apps restore the session with `user.login {auth_token}`. Since v0.12 (#9, D-79) each sign-in starts a new generation: `CookieGenerationStamp` (application interceptor) stamps every call with the generation it starts in, and `StaleCookieGuard` (network interceptor) drops the `Set-Cookie` of an answer to a call from before the latest sign-in, so a late anonymous session can't replace the signed-in one |
| `SessionStore` | Sign-in (`user.login` with email + password by POST) → keeps `a_token` (sealed since v0.25 with a keystore key, `TokenVault`, D-177), user id, nickname, gender in app-private prefs. When the first screen opens (not for background work, D-52), restores once in the background. After 10 idle minutes it checks the server session with `user.get_app_user` and signs in again with the token if needed; at most once per 30 s when Stips says "not signed in". `ensureSession(verify = true)` checks now whatever the 10 minutes say, and reports whether it signed in again: the repository uses it when a first page of chats, a chat or notifications comes back empty, and on pull-to-refresh (#9). Only `{"logged": false}` signs the user out (D-37). Sign out clears prefs and cookies |
| `StipsRepository` | Feeds, question, answers, channels (asset snapshot + live refresh), answer posting/editing/detaching, votes, pins, follow, profiles (page, graphs, flowered answers, thanks wall), notifications and unread counts, safe mode, bio, profile photo upload, chats. Memory cache for questions and answers already shown |
| `Notifier` | Opt-in. `JobScheduler` runs `NotificationCheckJob` every 15 minutes with any network (persisted across reboots; id 2104201000, far from WorkManager's own ids, D-72), and an inexact `ELAPSED_REALTIME` alarm runs `NotificationAlarmReceiver` every 1, 2 or 5 minutes while the phone is awake (each check sets the next; the job restarts the chain). Checks wait while the app is on screen (`MainActivity` sets `appVisible`) or the budget is low, and never overlap (a mutex). A check asks `messages.count`; it reads the notifications list when some are waiting, and the chats list when the unread count changed (or every 30 minutes); `NotifyRules` decides what's new by signature (D-73). Up to 5 notifications and 4 chats per check, in the *Answers and activity* and *Messages* channels (high importance). The first check after turning it on only records. The last check's result and time go to prefs for Settings (D-74) |
| `FeedCache` | Saves the first page of each list as JSON in app files; shown at once on the next launch, and by the widget |
| `HotWidgetFeed` | The widget's list: the first Hot page (now). Any screen that loads it updates the widget through `StipsRepository.onFirstPage`; by itself the widget asks Stips only when Android wakes it (hourly), its copy is over 30 minutes old and `RateGuard` allows; ⟳ always asks. One refresh at a time (D-51) |
| `ChatsWidgetFeed` | The chats widget's list: the first page of chats, from `StipsRepository.onConversations` (any screen that loads it). It watches `onUnreadCounts` and, only while a chats widget is placed, asks again when the count changes; also hourly when stale, and on ⟳; within `RateGuard`. Saved to `files/chats_widget.json` with the account's id; cleared on sign-out or another account (D-67) |
| `ServerClock` | The phone clock's offset from Stips', from answers' `Date` headers; applied only at 2 s or more. Feeds every "how long ago" (D-65) |
| `HomeSectionsViewModel` | The website-like Home: `feed.get` pages with one `random_order_number` per visit, personal (`userRelated`) then everyone's (`todayItems`) when empty; pages merged by heading (D-59) |
| `QuestionViewModel` (v0.10) | Easy reply: the reply target, the pointer written into the draft (`ReplyRefs`), its target remembered after posting (`ReplyTargets`), and the after-post correction by edit (D-68). Since v0.26 also while editing (D-195): `AnswerReplies.count` counts from where the answer is (the end for a new one, its own place for an edited one; `ReplyRefs.countTo`), `AnswerReplies.repliedTo` reads whom an edited answer already replies to, and saving an edit remembers or forgets its target (`ReplyTargets.forget`). Where a notification opens (`JumpRules`, with the last visit's `ReadMarks`, D-70). A queue of moderator lookups for answerers on screen, paced and capped (D-71) |
| `ConversationViewModel` (v0.12) | Easy reply in chats: the reply target, the carets written into the draft (`ChatRules.replyCount`, `ReplyRefs`), and a last count after fetching new messages, just before sending (D-75). `ChatSettingsContent` is the DM settings, shown as a sheet by the chats screens and as Settings → DM settings (D-76). Since v0.13 the "unread" mark on opening (`ChatRules.firstUnread`: the chats list's count kept by `StipsRepository.unreadInChat`, else `ChatReadMarks`, D-81). Since v0.26 the draft (D-196): read from `ChatDrafts` on opening, its reply found again on the first page (`restoreReply`), saved on every change, taken out while a message is on its way (`deliver` runs in `NonCancellable`, so leaving the chat at once doesn't stop a send), and read again on each resume (`syncDraft`), for a chat open twice. Drafts are kept only for the account the chat was opened by while it's still signed in (`draftOwner`) |
| `ReadMarks`, `ReplyTargets`, `UserBadges`, `ChatReadMarks` | Small stores in prefs: the newest answer shown per question (500), each easy reply's target (300), people's profile badges with a moderator's gender (3,000, two weeks; a day since v0.18; `version` redraws the marks), the newest message shown per chat (300, v0.13) |
| Account (v0.13) | `SessionStore.account`: `user.get_app_user` as `AppUser` (points, flowers, `moderator`, `ban`), read after restoring the session, after signing in, and when `StipsApi` sees `API_ERROR_BANNED` (its `onBanned` hook; `bannedSignals` counts refused actions, which go by POST, so the block screen shows again; a refused background read only reads the account). `CredRules` (pure) holds the rule book: ratings and rates, editing from 50, blocks under 30 and 20, the projection, milestones (D-83–D-86). `AppRoot` draws `BanScreen` over the app like the welcome; `knownCredibility()` gives screens the points when known. `NotificationKinds` (pure) tells the team's notices apart (D-82). An answer's edit history: `StipsRepository.answerRevisions`, `EditHistory` (pure: the versions, newest first) and `EditHistorySheet` (D-88) |
| `SavedStore` | Saved questions (id, title, cover, time) in prefs as JSON |
| `SettingsStore` | SharedPreferences exposed as `StateFlow` |
| `Timings` | Records load durations (feed page, question) for the "Loaded in" line and Settings → Diagnostics, both shown only in expert mode (D-62) |
| `AppUpdates` (v0.18) | Stips+'s own updates (D-134): `UpdateRules` (pure) reads GitHub's list of releases (pre-releases too) for the newest `build-N` with `stipsplus-N.apk`; a separate OkHttp client without cookies asks once a day as the app comes to the screen. Since v0.20 (D-145) *Update* opens `UpdateRules.downloadUrl` in the browser (the APK, only from the repository's release files, else the release's page); Stips+ downloads and installs nothing itself (v0.18–v0.19 did, through `cache/updates/` and a `FileProvider`). `SELF_UPDATE` turns it off for a Play build. Since v0.23 (D-156) it reads 20 releases, takes test builds (`dev-N`) only when *Test builds* is on and prefers the released copy of the same build; `downloads()` sums the release files' download counts for the creator (D-158) |
| `LinkPreviews` (v0.18) | What chat link cards show (D-136): a question (from the repository's cache when a list showed it, else `omniobj GET ask`) or a person (`omniobj GET user` and `profile.page_data`), kept for the app's session; one read at a time, waiting while `RateGuard` has no room; "missing" when Stips says there's nothing |
| `Tutorials` (v0.18) | The tips (D-138): per tip, how often it showed and whether its gesture was used (prefs `tutorials`), and which showed since the app started; `TutorialRules` (pure). `SwipeDrag.peek` slides an item as a drag (a finger takes over); `SwipeHintEffect` and `TipPill` show the words |
| `SendToViewModel` (v0.19) | *Send to…* (D-139): the picked people in order, at most `ShareRules.MAX_RECIPIENTS` (5, a constant, not a setting); sends the text to each in turn with `StipsRepository.sendMessage`, and reports whom it reached and whom it didn't; when none, the picks stay. The list itself is `ChatsViewModel`'s (paging as on Chats) and the people search Chats' own |
| Pinned chats (v0.21) | `PinnedChats` keeps them; `ChatsViewModel` reads them per account, `togglePin` (at most `ChatRules.MAX_PINNED`, 5), and `syncPins` after each load keeps their snapshots fresh. The screen shows `ChatRules.withPinned`: the pins (the loaded copy when there is one), then the others (D-151) |
| `Announcements` (v0.23) | D-157: `announcements.json` from raw.githubusercontent.com (its own OkHttp client, no cookies), at most every 3 hours as the app comes to the screen, 30 minutes after a failure; the last good file and the shown ids in prefs `announcements`. `AnnouncementRules` (pure) parses it (`parseOrNull`: null is "not the file", an empty list is a file) and picks the newest one for this app that wasn't shown; `AppRoot` shows it as a dialog unless a link opened the session, the intro, the blocked screen or a team notice is up; Settings → About shows the last one |
| Profile photo (v0.23) | D-159: `ImagePrep.decodeUpright` (`ImageDecoder` from Android 9, else `BitmapFactory` with EXIF), `PhotoCropDialog` (drag, pinch, double tap; `PhotoRules.coverScale`/`clampPan`/`cropSquare`), `ImagePrep.squareJpeg` (600 px on white); `StipsRepository.uploadProfilePhoto` uploads, compares the photo's stamp, renews the session and tries once more when it didn't change, then sets the avatar's square (`PhotoRules.thumbnailBox` on Stips' 300 px copy) |
| Feeds (v0.23) | D-166: `TagFeedStore` keeps the feeds (prefs `tag_feeds`, JSON) as a `StateFlow`. Since v0.24 (D-167) `TagFeedViewModel` (one per feed) lays its list out from `TagLists` (below) with `TagFeedRules.merge`: what's kept at once; tags never read are asked first (up to 1.2 s with nothing to show, then what answered); the lists due are read behind it and come in while the list's top is on screen (`setAtTop`, a 400 ms settle), otherwise at the top, the next visit or a pull; the next page takes kept pages first, then asks the tags holding the list back, keeping what's on screen still (`TagFeedRules.Held`: New's floor, Mixed's and Hot's laid-out tags; `TagListRules.keepShowing`). A refused request (`RATE_LIMITED`) stops a load; a deeper page that couldn't be read stops it there and shows the error. `FeedsScreen` loads only the settled page. A shared feed is a link (`TagFeedRules.shareLink`), parsed by `Links.deepLink` and opened on its own screen, `FeedPreviewScreen` (route `feedlink?link=…`, its own `TagFeedViewModel`), since v0.25 (D-183; a dialog until v0.24); in chats it's a card (`ChatLinks.Target.Feed`), drawn from the link alone |
| `TagLists` (v0.24) | D-167: each tag's lists (newest, hot week, hot month), by account and safe filter: memory (160 lists, least recently used out) and `cache/tag_lists/` (a JSON file per list named by its SHA-1, each question as Stips sent it; up to 40 MB and 800 files, least recently used out, checked every 25 writes). `read(key, page)`: 6 at a time (a semaphore), the same page asked once (shared `Deferred`s in the app scope, so a read the screen stopped waiting for still lands), folded in with `TagListRules.fold` and written behind (one writer, the newest each time); Stips' own failures are counted (`failed`). `known(keys)` never asks Stips. `changed` tells the feeds. Home's first page of New (`StipsRepository.onFirstPage`) goes into the newest-first lists it reaches (`absorb`); your pins (`StipsRepository.pins`) into the kept copies. Signing out clears it |
| `FeedWarmer` (v0.24) | D-168: started and stopped by `MainActivity` (`onStart`/`onStop`): 6 s after, then every 5 minutes or when the feeds change, reads the tops of the lists due (`TagListRules.warmKeys`, `due`), one every 1.5 s while `RateGuard.allowWarmup` (30 of 40 left) |
| Crash catcher | Default uncaught-exception handler writes `crash.txt` (version, device, stack trace), then defers to the system handler. Installed in `StipsApp.attachBaseContext`, before the libraries' start-up providers run (#7). The next launch shows the dialog |
| Voice notes (v0.25) | D-184: `Vocaroo` (pure) finds recordings in a text and picks the media server; `VoicePlayer` (in the container, built on first use) is one `MediaPlayer` at a time on the main thread: `prepareAsync` only on ▶, with Vocaroo's Referer and the app's User-Agent, the other server on a failure, a 20 s timeout. It holds transient audio focus (paused when ducked), listens for `ACTION_AUDIO_BECOMING_NOISY` while it plays, and follows the lifecycle of the screen that started it (`ON_STOP` pauses, `ON_DESTROY` stops). Rows (`VoiceNotes.kt`; since v0.26 right below their links, `Vocaroo.pieces`) register while on screen, so a tap on the link (AppRoot's `UriHandler`) plays it there; AppRoot keeps the screen on while one plays |
| The privacy screen and the chats lock (v0.25) | D-175, D-176: `PrivacyRules` (pure) says what the window does and when chats lock again; AppRoot applies `FLAG_SECURE` and `setRecentsScreenshotEnabled` as the settings and the route change. `ChatLock` (in memory, so a new start is locked) is opened by `DeviceAuth` (`BiometricPrompt` from Android 10, `createConfirmDeviceCredentialIntent` before) and told by `MainActivity` when the app leaves and comes back (not on a rotation). `ChatLockGate` wraps the `chats`, `conversation` and `send` routes; the chats widget leaves out the text while the lock is on |
| Token sealing (v0.25) | D-177: `TokenVault` (AES-GCM, an AndroidKeyStore key `stipsplus.session`) and `SealedText` (the stored format, pure). `SessionStore` seals on saving, unseals on starting, seals a token kept before 0.25, and signs out only when one can never be unsealed (its key gone, the text damaged); a keystore that doesn't answer leaves it for the next start |
| Search (v0.26) | D-186 to D-189: route `search?q=…`. `SearchScreen` shows recent searches and suggestions, then Questions \| Topics \| People, opening on `AppSettings.searchTab`; Home's `SearchBarRow` is a button that opens it. Home's pill and the screen's field share bounds (`searchBarMorph`, `ui/search/SearchMorph.kt`): AppRoot wraps the NavHost in a `SharedTransitionLayout` and gives Home and the search screen their `AnimatedVisibilityScope` (`LocalSharedTransitionScope`, `LocalScreenVisibilityScope`); `NavMotion` unfolds the screen (`expandVertically` from the top) and keeps Home under it while `Motion.search` is on, which "Less" keeps. `SearchLookup` (a ViewModel) asks `item.tag_suggest` and the people search 400 ms after typing stops, from 2 letters, and keeps the last 30 answers. The order and date chips make Google's sort expression (`StipsSearch.range`, `sortExpression`). `QuestionResults` shows `SearchPage`: a ViewModel holding one WebView in a `MutableContextWrapper`, so the results survive a trip to a question and a rotation; it's destroyed with the screen. On screen the WebView sits in a `FrameLayout` of that screen's own, with the activity as its context; off screen it's in no frame, with the application's, and the tap handler (`onOpen`) is set only while the results are on screen, so no old activity is kept. A frame that leaves after the next one took the WebView leaves it alone. The page comes from the app's assets through `shouldInterceptRequest` on `appassets.androidplatform.net` (anything else there is a 404). A new query or order runs in place (`evaluateJavascript` with `StipsSearch.searchScript`); the page answers `true` when it takes one, and otherwise it's loaded again. New colors, language, safe filter, text size, words or pictures setting load it again, and so does a search before it loaded or after it failed. Each load is numbered in its address (`&load=N`), so only the newest load's end counts as loaded. Its title says its state; Google's script failing, or not starting within 20 s, is an error with *Retry*. Every navigation but the page itself (and an ad frame loading by itself) is a tap: `StipsSearch.target` undoes Google's redirect and AppRoot's `UriHandler` opens it. A crashed renderer (`onRenderProcessGone`) drops the WebView and *Retry* makes another. `SearchHistory` keeps 10 searches in `noBackupFilesDir/search_history.txt` |

## 6. Data layer

| Store | What | Where |
|---|---|---|
| `session` prefs | `a_token` (sealed since v0.25, D-177), user id, nickname, gender | App-private |
| `settings` prefs | Theme, colors, images, animations, Live, phone notifications; v0.9: Home's layout and options, start tab, order of answers, seconds, expert mode, whether the welcome was answered; v0.11: how often to check, whether the notifications offer was answered, whether to hide reply carets; v0.12: the chats' own easy reply, quotes, hidden carets and message notifications; v0.25: the privacy screen's two switches, the chats lock and its minutes; v0.26: how search starts and how its results look | App-private |
| `notify` prefs | What the checks have seen (v0.11: each notification's signature, each unread chat's newest message, the unread count), the last check's result, and when Android last ran one | App-private, cleared when turned off |
| `notify_tap` prefs | A random key made once (v0.18): the app's own notification taps carry it, so another app can't make Stips+ show a team notice or mark notifications read | App-private, never cleared |
| `saved` prefs | Saved questions | App-private |
| `files/feed-*.json` | Last-seen first page | App-private |
| `files/chats_widget.json` | The chats widget's copy of your latest chats (D-67) | App-private, deleted on sign-out |
| `read_marks`, `reply_targets`, `user_badges` prefs | The newest answer shown per question; easy replies' targets; answerers' badges (v0.10, D-68, D-70, D-71; checked again daily since v0.18) | App-private; ids and badge names only |
| `updates` prefs | The newest build GitHub listed and when it was checked, the build put off with *Later* (v0.18, D-134). v0.20 deletes the `cache/updates/` folder where 0.18 and 0.19 kept their downloads | App-private |
| `tutorials` prefs | How often each tip showed and whether its gesture was used (v0.18, D-138) | App-private |
| `pinned_chats` prefs | Pinned chats per account (`pins_<id>`, v0.21, D-151): each one's id, nickname, photo, special marks, last message and time, in pin order; no unread counts or presence | App-private; backed up with the settings |
| `app_language` prefs | The app's language before Android 13 (v0.21, D-150); from 13 Android keeps it (`LocaleManager`) | App-private |
| `files/crash.txt` | Last crash | App-private, deleted after the dialog |
| `no_backup/search_history.txt` | The last 10 question searches, newest first (v0.26, D-186) | App-private, in Android's no-backup folder; *Clear* deletes it, and a long press deletes one |
| Coil disk cache | Images | App cache dir, 64 MB |

Backups (`res/xml/backup_rules.xml`, and `data_extraction_rules.xml` for Android 12+'s cloud backup and device transfer) carry everything but `session` prefs, `anonymous_answers` prefs and `files/chats_widget.json`, so a reinstall gets its settings back but not the sign-in. Whether the intro was seen is the file `intro_seen` in Android's no-backup folder (`noBackupFilesDir`), never backed up, so a reinstall shows the intro anyway, with the restored settings (D-148; build 33 had turned backups off, D-146).

## 7. Platform integrations

- `ACTION_SEND` for sharing links and, since v0.19, a message's text (its *Share*); since v0.23 also a picture, from the viewer's ⋮ (D-160), through a `FileProvider` (`${applicationId}.files`) that shares only `cache/shared/`, where the picture is copied for the moment (older copies go after an hour); `ACTION_VIEW` for the site, sign-up and password reset.
- A share target (v0.19, D-139; v0.18 opened shared Stips links, D-135): `ShareActivity` (no window, not in recents) takes `text/plain` only, makes it plain with `ShareRules.clean` and hands it to `MainActivity` (`ACTION_SEND_TO_CHATS`), which cleans it again (the action can come from any app) and opens *Send to…*; without text, a short toast. Nothing is sent before the user picks chats and taps send.
- Intent filter for `https://stips.co.il/ask/…`, `/profile/…` and `/messages` (no `autoVerify`; users enable it under *Open by default*). Since v0.23 a second one, with `autoVerify`, for shared feeds, `https://www.shimshii.com/stips-plus/feed…` (D-166): the site's `/.well-known/assetlinks.json` names the app's signing key, so Android 12+ opens them in Stips+ without asking (older Android verifies a whole app at once, and can't for stips.co.il).
- The app's language (v0.21, D-150): from Android 13 `LocaleManager.setApplicationLocales` with `android:localeConfig="@xml/locales_config"` (`en`, `he`), so the phone's Settings → Apps → Stips+ → Language offers the same and Android recreates the screen in it; before 13, `StipsApp` and `MainActivity` wrap their base contexts (`attachBaseContext`, a locale-only `createConfigurationContext`, and `Locale.setDefault`) and a change recreates the activity. The app context keeps the old language until the next start there.
- `POST_NOTIFICATIONS` (asked only when the user turns phone notifications on), `RECEIVE_BOOT_COMPLETED` (keeps the persisted job) and `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (Android's own "let Stips+ run in the background?" dialog, v0.11). The photo picker (`PickVisualMedia`) needs no storage permission.
- System splash (Android 12+) from the window background; adaptive + themed (monochrome) launcher icon of our own (no Stips logo).
- Static launcher shortcuts *Hot* and *Chats* (`res/xml/shortcuts.xml`, D-57), with adaptive icons.
- Two Glance app widgets: "Hot right now" (D-51) and the chats widget (D-67), each with a pin request from Settings.

## 8. Permissions

| Permission | Why |
|---|---|
| `INTERNET` | Talk to Stips and load images |
| `ACCESS_NETWORK_STATE` | Notice network changes (#3); JobScheduler needs it for a job that waits for a network (#1, #2) |
| `POST_NOTIFICATIONS` | Phone notifications, asked when the user turns them on (v0.2) |
| `RECEIVE_BOOT_COMPLETED` | Keeps the notification job after a restart |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Shows Android's own question, "let Stips+ always run in the background?", so notification checks aren't held back for hours (v0.11, D-72). The user decides; nothing changes without that dialog |
| `USE_BIOMETRIC` | The chats lock's fingerprint or face prompt (v0.25, D-176), only once the lock is on |

Nothing else: no location, contacts or storage, and no permission to install apps: v0.18–v0.19 had `REQUEST_INSTALL_PACKAGES` for their own updates, and Play Protect took them for harmful (v0.20, D-145). CI fails a build whose APK asks for it.

## 9. Networking and security

- HTTPS only (`usesCleartextTraffic=false`).
- The password is sent once, by POST in the request body, to `https://stips.co.il/api`; it's never written to disk or logs.
- The session token is stored app-private and excluded from cloud backup and device transfer (`dataExtractionRules`, `fullBackupContent`), as is the list of questions answered anonymously (v0.14). Since v0.25 it's encrypted with a key that Android's keystore keeps (D-177).
- Vocaroo (v0.25, D-184): `media.vocaroo.com` and `media1.vocaroo.com`, only after ▶, through Android's `MediaPlayer` (its own HTTP stack, under the app's network rules: HTTPS, system certificates), with Vocaroo's Referer and no cookies.
- The privacy screen and the chats lock (v0.25, D-175, D-176): §5. [SECURITY.md](SECURITY.md) says all of this for users.
- Search (v0.26, D-186): the one WebView in the app, for Google's search element only. JavaScript is on (Google's element needs it); there's no `addJavascriptInterface`, no file or content access, no mixed content, no third-party cookies, no zoom, no new windows and no geolocation. The page is the app's own asset, served on Android's reserved `appassets.androidplatform.net`. It loads Google's `cse.js` with Stips' engine id and shows results only. Nothing it opens loads in the WebView: every tap comes to the app, which opens it as a link (a question in the app, the rest in the browser). The words searched go to Google; nothing else of the user's does.
- User-Agent: `StipsPlus/<version> (Android <release>; unofficial; +https://github.com/EyalShimshi/stips-plus)`. The repository was called `better-stips` until v0.16 (build 28); GitHub sends the old address to the new one.
- No logging of request bodies. No third-party SDKs (the search page loads Google's search element, v0.26).
- Updates (v0.18, D-134): the only other server is GitHub (`api.github.com` once a day; since v0.23 also `raw.githubusercontent.com` for announcements, at most every 3 hours, D-157), on its own clients without cookies. Since v0.20 (D-145) the APK is downloaded by the browser, only from this repository's releases; Android's installer checks that it's signed with the app's key.
- Hidden profile fields the API returns (for example birth dates) are never shown or stored; only the signed-in user's own gender is kept, to pick the anonymous nickname as the site does.

## 10. Distribution constraints

- Sideloaded APKs from the repository's releases (public since v0.14), offered inside the app since v0.18 (D-134); since v0.23 (D-156) every build is first a test build (`dev-N`, offered only with *Test builds* on), and the owner releases one to everyone with the Release workflow; Play Store only with Stips' permission (and Play's impersonation/IP policies), with `SELF_UPDATE` off.
- One signing key for every build (SPEC-05 §4).

## 11. Technical spikes (verify on the owner's device)

| ID | Question | How we'll know |
|---|---|---|
| S-01 | Does `user.login` return `a_token` and `appUser.id` as the web code expects? | Sign-in succeeds; Profile shows the nickname |
| S-02 | Does `user.login {auth_token}` restore the session after a restart? | Kill the app, reopen: still signed in, answering works |
| S-03 | Does `omniobj PUT ans` post an answer and return `newid`? | The answer appears on the site too |
| S-04 | Message list and thread shapes (`messages.list`, `messages.from_user`) | Conversations show names and last messages |
| S-05 | `item.vote` toggling | The score matches the site after a refresh |
| S-06 | Hebrew strings from `values-iw` on the owner's phone | The UI is Hebrew and right-to-left |
