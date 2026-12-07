# Maintaining Stips+

*For the owner and maintainers: how builds are made, installed and kept healthy.*

## Release flow

1. Push to `main` (the agent does it, or you push from your editor).
2. GitHub Actions ([build.yml](.github/workflows/build.yml)) compiles and signs the APK, checks it ([tools/check_apk.py](tools/check_apk.py)), runs the unit tests, then opens it on an Android 15 emulator ([tools/launch_test.sh](tools/launch_test.sh)): over the newest earlier release that opens, as a fresh install (which must show the intro's first page, "Welcome"), a second time, and from each launcher shortcut. Then it publishes a **test build** (#41, D-156): a pre-release `dev-<run>` named "Stips+ <version> (test)", with `stipsplus-<run>.apk`, at once (no approval since v0.23). Only apps with Settings → About → *Test builds* on are offered it; everyone else gets a build when you **release** it (see "Test builds and releases" below). CI keeps only the newest 5 test builds. The release notes are [RELEASE-NOTES.md](RELEASE-NOTES.md) (update it every round) followed by the launch test's results.
   - The `release` environment (Settings → Environments), which held releases for your approval in v0.14–v0.22, isn't used any more; you can delete it.
3. A build takes about 15 minutes of runner time (free for a public repository): about 5 to build and test, 10 on the emulator. A hotfix you ask to rush can skip the emulator with `[skip launch]` in its commit message (build 30): the test build still publishes, and its notes and `status.md` say the launch test was skipped. Don't use it for changes to startup, libraries or R8's rules.
4. Errors appear in a box on the run's **Summary** page, and in `status.md` on the `ci-status` branch. A failed launch test lists each step's verdict and the crash's stack trace; screenshots, logcats and the screen's text are in the run's `launch-test` artifact, kept only when the test fails (for 5 days): they show Stips' live posts, and a public repository's artifacts are public (#14). The summary that goes into release notes and `status.md` holds only verdicts and the app's own words.
5. A red build is fixed before any new work. No test build is published for it.

**Versions:** `versionCode` is the CI run number. `versionName` is `<major>.<minor>.<run>`; raise `versionMajorMinor` in [app/build.gradle.kts](app/build.gradle.kts) every round.

### Opening a release on another Android version

Actions → **Launch test** → Run workflow ([launch-test.yml](.github/workflows/launch-test.yml)): a release tag (for example `build-10`), an emulator API level (`35` Android 15, `36` Android 16, `37.0` Android 17), and optionally an earlier release to update from. The Android 17 image took over 10 minutes to boot on GitHub's runners, so that workflow waits up to 20.

### Shrinking rules (#7)

Release builds are shrunk by R8. Libraries that create classes by name need their constructors kept. Since AGP 9, R8 reads library rules written as `-keep class X` strictly and drops the constructor. That crashed builds 7–9 at launch (WorkManager's database, through the widget's Glance). [gradle.properties](gradle.properties) restores AGP 8's reading (`android.r8.strictFullModeForKeepRules=false`), [app/proguard-rules.pro](app/proguard-rules.pro) keeps the known constructors, and `check_apk.py` fails the build if one goes missing. When adding a library that creates classes by name, add its base class to `check_apk.py`.

## Reading CI results without the website

Every run also writes its outcome to the `ci-status` branch, which git can read without the website:

```powershell
git fetch origin ci-status
git --no-pager show origin/ci-status:status.md
```

`status.md` holds the run number, commit, the result of each job (`build-and-tests`, `launch-test`; `release` says "test build dev-<run>" when both passed, or the launch test was skipped with `[skip launch]`, else "skipped"), which key signed the APK (with its certificate digest), the APK size, and the error lines (build errors, the APK check, test failures, the launch test). It never contains secrets.

## The signing key

- Every build is signed with one key, so updates install over each other.
- CI restores it from the repository secret `SIGNING_KEYSTORE_BASE64` (Settings → Secrets and variables → Actions) into `~/.android/debug.keystore`. The release build type signs with that keystore (alias `androiddebugkey`, the standard debug password).
- **Expected certificate SHA-256:** `c0118f1a84a763a7bc13ae6f9c89803c49978745d74bb931b0bb9e16521e352c`. Every run's `status.md` shows `signing:` and `cert-sha256:`; a different digest means the APK won't install over the others.
- **Backup:** `%USERPROFILE%\.android\stipsplus-signing.keystore` on the owner's computer. Keep a second copy somewhere safe. If it's lost, a new key means uninstalling the app (losing saved questions) to update.
- Without the secret, CI signs with a throwaway key and warns in the summary; such builds don't install over the others.
- To recreate the secret from the backup:

  ```powershell
  [Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\stipsplus-signing.keystore")) | Set-Clipboard
  ```

## Installing builds

See [README.md](README.md#install). Expect Android's "unknown apps" prompt for the browser; Play Protect may offer to scan the app first. From v0.18 on, the app offers new builds itself (D-134); since v0.20 its *Update* opens the APK in the browser (D-145), so installing an update is the same as the first install.

## When Stips changes something

Symptoms: feeds or questions stop loading, or show "Stips answered in a way the app doesn't understand".

1. Probe the API from PowerShell (read-only, no account needed):

   ```powershell
   $p = [uri]::EscapeDataString('{"method":"ask.new","page":1}')
   (Invoke-WebRequest "https://stips.co.il/api?name=objectlist&api_params=$p" -UseBasicParsing).Content.Substring(0, 600)
   $o = [uri]::EscapeDataString('{"objType":"ask","data":{"id":19745077}}')
   (Invoke-WebRequest "https://stips.co.il/api?name=omniobj&rest_action=GET&omniobj=$o" -UseBasicParsing).Content.Substring(0, 600)
   ```

2. Compare with [SPEC-04 §2](SPEC-04-data.md#2-api-reference). If the website's bundle changed, download `main.*.js` (linked from `https://stips.co.il/`) and search it for `name:"` to list the API calls.
3. Fix the parser in [Parsers.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/parse/Parsers.kt), add a trimmed, anonymized fixture under `app/src/test/resources/fixtures/`, and a test.
4. **If Stips blocks the app** (for example by its User-Agent), stop and talk to them. Don't work around it.

**Account calls** (profiles, pins, notifications, thanks wall; SPEC-04 §2.3) can't be probed without signing in. Check them on the phone: open your profile (counts, graphs, thanks wall), the bell on Home, and pin and unpin a question. A profile is public, so `profile.page_data` and `profile.actions_chart` can still be probed from PowerShell with any user id:

```powershell
$p = [uri]::EscapeDataString('{"userid":2042,"action":"ans"}')
(Invoke-WebRequest "https://stips.co.il/api?name=profile.actions_chart&api_params=$p" -UseBasicParsing).Content.Substring(0, 300)
```

## When Stips stops answering (issue #3)

The app keeps a network log: Settings → Diagnostics → Network log (Diagnostics appears once expert mode is on, at the bottom of Settings; Copy, Share, or Report on GitHub, which copies it for pasting). Each line is one request or event:

```
10:01:02.345  http     objectlist -> 200 | h2 reused #1a2b 104.26.13.211 | 312 ms | 9 KB | ray=… cache=DYNAMIC
10:01:05.120  http     messages.count FAILED SocketTimeoutException: timeout | h2 new #3c4d 104.26.13.211 | 20011 ms
10:01:06.410  api      profile.actions_chart: IP_RATE_LIMIT …
10:01:06.410  limit    before this refusal: 31 requests in the last minute, 97 in 5 minutes, 102 in 10 minutes (102 since 3:38 ago)
10:01:06.411  limit    Stips said IP_RATE_LIMIT: no requests for up to 60 s, one try a minute (refusal 1)
10:01:09.000  session  signing in again with the saved token failed: RATE_LIMITED; keeping the session
10:01:30.000  network  now on cellular
```

How to read it:
- **`IP_RATE_LIMIT` and `limit` lines:** Stips refused this address (#5, SPEC-04 §2.10). The first `limit` line says how many requests went out in the last 1, 5 and 10 minutes; "Stips answers again, m:ss after it started refusing" says how long it lasted. During a pause the app sends nothing but one try a minute. If it happens at the app's normal pace, Stips may have changed its rules: compare with the official app (next line).
- **`-> 429` or `-> 403`** (often with `mitigated=…`): Cloudflare is limiting this phone's address; the app pauses the same way.
- **Comparing with the official app:** record it with PCAPdroid and export both the pcap and the CSV (the CSV lists the connections: the API and `cdn.stips.co.il` share one). The traffic is encrypted, but each request's size and timing tell API calls from images: Stips' server answers a feed in 180–430 ms with about 8.7 KB (small calls can be under 100 ms, under 2 KB), while Cloudflare answers cached images in under 80 ms with bigger bodies. PCAPdroid captures IPv4 only by default, so the recording runs on a different address than the phone's IPv6. The official app is the website in a WebView.
- **`FAILED … Timeout` or `ConnectException` on new connections:** the network (or Cloudflare dropping our address) — compare with `network` lines.
- **`FAILED` on `reused` connections only, then fine on `new` ones:** a stale connection; the app drops idle connections after any failure and on network changes.
- **`session` lines** show sign-ins with the saved token; only "rejected the saved sign-in (logged: false)" signs the user out. "kept the signed-in session: … from before the sign-in brought another" is the #9 race being stopped (below); it's harmless.
- **`api … BAD_RESPONSE (body starts: <!DOCTYPE …)`:** Stips sent a web page instead of JSON (a challenge page or an error page).

The log never contains request parameters, cookies, tokens or text the user wrote.

## Phone notifications

- Off by default; signed-in users are offered them once (`NotificationsPrompt`). When turned on (Settings → Notifications and widgets, the card on the notifications screen, or the offer), `Notifier.schedule` registers job **2104201000** with Android's JobScheduler (every 15 minutes, any network, kept across reboots) and sets an alarm for every *How often* minutes while the phone is awake (`NotificationAlarmReceiver`, `ELAPSED_REALTIME`: it never wakes the phone). Turning it off cancels both and forgets what was seen. v0.2–v0.10 used job id 4201; WorkManager (the widgets) numbers its own jobs from 0, so ours moved far above, and the old one is cancelled if it's ours (D-72).
- Each run asks `messages.count` and reads the bell's first page (`notifications.list`) every time since v0.17 (D-122, D-123): other apps on the account zero Stips' count of unseen notifications, so it can't say when to look. Reading it makes Stips treat them as seen, as when the bell is opened on the site; what's new goes to `SeenNotifications.learn` for the bell's badge. `messages.list` is read when the unread count changed or every 30 minutes. `NotifyRules.pick` decides what's new by signature and by Stips+'s own record (D-73, D-123), and `RULES_VERSION` makes the first check after a change of rules only take note. Updates on one question share one phone notification (tag `question`, the question's id). Checks skip while the app is on screen (`Notifier.appVisible`) or the request budget is low; skips and results go to the network log ("notifications").
- **Channels (v0.15):** `stips_answers` (updates), `stips_flowers` (flowers and thanks), `stips_system` (Stips' team and anything unknown) and `stips_messages`; `NotificationCategories.of` picks the channel, the same rule as the bell's chips. `ensureChannels` deletes v0.2–v0.10's `stips_updates` and v0.11–v0.14's `stips_activity`. Android keeps a channel's sound and importance once the user touches them, so changing a channel's defaults means a new id (and deleting the old one).
- Turning them on also asks Android to let Stips+ run in the background (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`). Without that, Samsung and others hold jobs back for hours. Settings shows the state, the last check and the fixes (D-74).
- Debug on a connected phone: `adb shell cmd jobscheduler run -f io.github.eyalshimshi.betterstips 2104201000` runs the job now; `adb shell dumpsys jobscheduler | Select-String betterstips` shows when it last ran; `adb shell dumpsys alarm | Select-String betterstips` shows the alarm; `adb shell am get-standby-bucket io.github.eyalshimshi.betterstips` shows Android's standby group (also in expert mode).

## Widgets

- Two Glance widgets: "Hot right now" (`HotWidget`, `HotWidgetFeed`) and Chats (`ChatsWidget`, `ChatsWidgetFeed`). Each feed listens to the repository (`onFirstPage`, `onConversations`, `onUnreadCounts`), so lists that screens load anyway reach the widgets at no cost.
- The chats widget asks Stips only while it's placed (`AppWidgetManager.getAppWidgetIds`), when the unread count changes, hourly when stale, or on ⟳. Its copy (`files/chats_widget.json`) holds private message previews: keep it in the backup exclusions (`res/xml/backup_rules.xml`, `data_extraction_rules.xml`) and deleted on sign-out.
- A widget row opens a chat through the private action `…action.CHAT` with a `stipsplus://chat/<userId>?name=` address (`Shortcuts.chatUri`); each chat's address differs so Android keeps the taps apart. Message notifications open chats the same way (v0.11).

## The website-like Home

`feed.get` (SPEC-04 §2.11) is the site's home. If its sections stop loading, open `https://stips.co.il/` in a browser's developer tools, find the `feed.get` call and compare its parameters (`random_order_number`, `feed_type`) with `StipsRepository.homeSections`. Organizations without a Stips flag are listed in [SpecialAccounts.kt](app/src/main/java/io/github/eyalshimshi/betterstips/SpecialAccounts.kt) (`verified = true`; see "Special accounts" below).

## Replies, notifications and moderators (v0.10)

- **Caret pointers** are read and written in one place, `util/ReplyRefs.kt`, tested on real answers in `RulesV10Test` and `RulesV11Test`. If people start writing pointers another way, add the form there with an example. Counting relies on Stips listing answers oldest first (SPEC-04 §2.12). The answer's text is shown as written; only the *Hide the carets* setting (`hideLeading`) drops the opening pointers.
- **Where a notification opens** is decided in `util/JumpRules.kt`. Stips' notification texts aren't in the site's code, so the "N new answers" count is a guess at their wording. With expert mode on, { } on a notification shows its type, its raw JSON and where the app opens it; fix the patterns there when a text is read wrong.
- **Moderator marks** come from people's profile badges (`profile.page_data`), cached in the `user_badges` prefs for a day (two weeks until v0.17). If the marks cost too many requests, lower `MAX_BADGE_LOOKUPS` in `QuestionViewModel`, or raise `UserBadges.TTL_MS`.

## Chats, text and the session (v0.12)

- **Easy reply in chats** uses the same `ReplyRefs` as answers; `ChatRules.replyCount` counts from the bottom of the loaded chat. Stips has no way to edit or delete a message (the site's code has `messages.list`, `from_user`, `get_single_message`, `send`, `count`, `block_user`), so the count is redone once just before sending, after fetching new messages, and never after. The DM settings live in one composable, `ui/chats/ChatSettings.kt`, shown both as the ⚙ sheet on the chats screens and as Settings → DM settings: add DM options there, not in two places.
- **Text arrives HTML-escaped.** Parsers read people's text with `text(key)` / `decodedText()` (`data/parse/JsonAccess.kt`), which decode entities once (`decodeEntities` in `util/TextUtils.kt`). Use them for any new text field; don't decode again later (`&amp;lt;` must stay `&lt;`). Unknown entity names are left as they are; add one to the table when a new one shows up raw.
- **The session cookie (#9).** Stips gives any request without a session cookie a new anonymous one. `CookieGenerationStamp` tags each call with the jar's sign-in generation; `StaleCookieGuard` (a network interceptor, so it runs before OkHttp saves cookies) starts a new generation on each `user.login` answer and drops `Set-Cookie` from answers to calls that started in an older one. Keep both in the client (`StipsApp.httpClient`), in that order. Lists that come back empty and pull-to-refresh on chats and notifications check the session with `user.get_app_user` (`ensureSession(verify = true)`) and fetch again if it had to sign in. `SessionCookieRaceTest` replays the race with MockWebServer.
- **Back to the top:** the bottom bar sends a reselected tab's route through `LocalTabReselects`; a screen joins with `ScrollToTopOnReselect(route, listState)`.

## Credibility, Stips' team and unread bars (v0.13)

- **Stips' rules live in `util/CredRules.kt`** (pure, `RulesV13Test`): the rating table and its rates, editing from 50, blocks under 30 and 20, the projection and the milestones. If Stips changes its rule book, change the numbers there; the profile's gauge and sheet (`ui/user/CredibilitySheet.kt`), the block screen (`ui/account/Account.kt`) and the 50-point gate on easy reply follow. The rating names are strings (`cred_rating_*`).
- **The account** is `SessionStore.account`, read from `user.get_app_user` after the session is restored (`AppContainer.warmUp`), after signing in, and when `StipsApi.onBanned` fires (`API_ERROR_BANNED`, at most once a minute). Points or flowers it leaves out stay null: never treat them as 0, or every account would look blocked. `knownCredibility()` is the screens' way in.
- **The team's notices** are told apart in `util/NotificationKinds.kt`. Their types aren't in the site's code, so the rules read `msgText`, `pointsRemoved`, type words and phrases ("נמחק", "הוסר", "דיווחת"); words count only for the team's notices and unknown types, since ordinary notifications quote question titles. When a real notice is labeled wrong, expert mode's { } shows its type and kind: add the type word or phrase and a test.
- **Unread bars:** questions get theirs from `JumpRules.unread` when a new-answers notification opens them (`QuestionUiState.unread`, dropped on refresh and on posting). Chats get theirs from `ChatRules.firstUnread`: the chats list's `newCount` kept in memory (`StipsRepository.unreadInChat`), else `ChatReadMarks` (the newest message shown per chat). Stips' messages have no read flag; if one appears, prefer it.
- **Edit history (#10):** `omniobj_revision.for_item` lists an item's earlier versions newest first; `Parsers.answerRevisions` reads each one's `jsonstring` (the fields as they were before the next edit) and `editor`, and `EditHistory.versions` (pure, `EditHistoryTest`) lines them up as the site does, filling unchanged fields from the current answer. Questions have the same list (`itemObjType: "ask"`, fields `q`, `text_content`, `tagslist`) if their history is wanted too. If versions ever come out in the wrong order, check the order Stips returns (the site assumes newest first).
- **Reloading on re-tapping a tab:** `ScrollToTopOnReselect(route, listState, onRefresh)` refreshes as it scrolls up; each tab passes its own refresh.

## Special accounts, pictures, export and the settings (v0.14)

- **Special accounts** are in [SpecialAccounts.kt](app/src/main/java/io/github/eyalshimshi/betterstips/SpecialAccounts.kt), at the top of the code: a badge by someone's name (Hebrew and English words, a color) or an organization's blue check (`verified = true`). Add a line, push, and it reaches phones with the release. It's code on purpose (#14): a list downloaded at run time could be changed by anyone who manages to write to the repository, and would put a badge on any account in every installed app. `RulesV14Test` checks the list (unique ids, short one-line badges, opaque colors).
- **Picture links (#15):** [ImageLinks.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/ImageLinks.kt) knows imgbb pages (`ibb.co/<id>`) and image files on `i.ibb.co`, `i.imgur.com` and `i.postimg.cc`; any other link stays a browser link. An imgbb page is read for the picture as uploaded (v0.26, #54): the page itself (`https://ibb.co/<id>`, about 6 KB with gzip; `ImageLinkResolver` reads its first 64 KB at most, no cookies), whose `og:image` (or `image_src`) `ImageLinks.fromPage` takes; only an https image on `i.ibb.co`. When the page can't be read, its oEmbed answer (`https://ibb.co/<id>/oembed.json`, under 1 KB) still gives imgbb's medium copy (SPEC-04 §2.20). If pictures look small again, imgbb changed its page: open one in a browser, view its source, and fix `ImageLinks.fromPage` (and `RulesV26Test`). The viewer decodes the full picture at up to 4096 px (`FULL_DECODE_PX` in ImageViewer.kt). An attached picture link is a link like any other: a tap goes through AppRoot's link handler, which opens the viewer (D-191). To add a host, add it to `DIRECT_HOSTS` (image files only) and to the README's network table.
- **Emojis (#12):** questions and answers drop emojis as they're typed ([EmojiFilter.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/EmojiFilter.kt)): Stips' server cuts their text at the first one. Chats keep them. If Stips ever stores them, remove the filter from the composer, the ask screen and the question editor.
- **Jumps (#12):** a reply's quote or carets move the list as little as possible ([JumpScroll.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/JumpScroll.kt), pure; [Reveal.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/Reveal.kt) reads the list's layout): nothing when the item is in sight whole, otherwise just enough to show it a tenth of the screen from the edge. Chats are reversed lists; the plan works in the list's own coordinates.
- **Exporting a thread (#16):** [ThreadExport.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/ThreadExport.kt) (pure) writes Markdown or JSON; the dialog copies or shares it. Very long threads can be over Android's limit for the clipboard or sharing: the dialog says so instead of crashing.
- **The bio line (#12):** [BioPromo.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/BioPromo.kt) holds the words and the link, the app's page since v0.18 (`LINK`); bios with the Google Play link of v0.14–v0.17 still count (`MARKERS`).
- **Settings and the intro (#12):** the pages are `SettingsPage`; their pictures are in [Previews.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/settings/Previews.kt), drawn with the theme and the current settings (the DM settings sheet shows `ChatPreview` too). The intro is [IntroScreen.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/signin/IntroScreen.kt); its first page must keep the line "Welcome" (`welcome_title`), which the launch test looks for. Settings → About shows it again through `LocalShowIntro`.
- **Signing out (#14)** clears the account's notifications (`Notifier.forgetAccount`) and its local lists (anonymous answers, read marks, chat read marks, reply targets, seen notifications) through `SessionStore.onSignedOut`. A new per-account store should be cleared there too.

## Notifications, motion and swipes (v0.15)

- **The bell's categories (#13)** are in [NotificationCategories.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/NotificationCategories.kt) (pure, `RulesV15Test`): the category of each `NotificationKinds.Kind`, the day sections, a row's sentence with its total (since v0.18, in place of the summary line; it counts answers with `JumpRules.newAnswerCount`) and which team notices pin (`PIN_DAYS`). A new kind goes to *System messages* until it's given a category there. "Opened" marks for pinned notices are kept per account in `SeenNotifications` (newest 300) and cleared on sign-out with the rest.
- **Rows and the badge (v0.17):** `NotificationCategories.rows` puts a question's updates in one row (`rowKey`: `q<question>` for an update, `n<id>` otherwise; the bell, its badge and the phone's notifications all use it), and `focusFor` opens a row at all its new answers (`RulesV17Test`). The badge is `SeenNotifications.waitingRows`: what `learn` found new in a page read outside the bell (`fresh`: past both the bell's `lastSeenId` and the newest id checks read, so a read that crossed the bell's own can't bring back what it showed), until `markSeen` passes it. When to read the page while the app is open is `BellRules` (AppRoot's 10 s loop). If Stips ever sends a per-app or per-item "seen" call, prefer it.
- **Titles and photos on rows** (the *Show questions' titles and photos* option) come from `StipsRepository.cachedQuestion`, else one `omniobj` fetch per question, queued in `NotificationsViewModel` (`GLANCE_GAP_MS` apart, only while `RateGuard.allowBackground()`). The option is off by default because each new question costs a request.
- **Animations (#18)** are `Motion` in `SettingsStore.kt`: six kinds (screens, jumps, scrolling to the top, glow, moving elements, quick) and the presets. Read `LocalAppSettings.current.motion` and check the kind your animation belongs to; don't add a separate switch. Durations that should follow *quick* multiply by `Motion.pace`; the glow is `glowOnce` in [Motion.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/Motion.kt). Screen transitions are `NavMotion` in `AppRoot.kt`.
- **Swipe actions (#18):** [SwipeActions.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/SwipeActions.kt) draws a row that slides both ways; [QuestionActions.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/question/QuestionActions.kt) runs a question's actions anywhere in the app (`QuestionActionsHost` in `AppRoot` gives it the snackbar and its dialogs) and `SwipeableQuestionRow` is what lists use. Which actions apply to whom is [SwipeRules.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/SwipeRules.kt). An answer's left swipe runs the entry of its ⋮ menu tagged with the same `AnswerSwipe` (`MenuEntry.swipe` in `QuestionScreen.kt`), so a swipe can't do what the menu wouldn't offer; a new menu entry that should be swipeable needs a tag, a value in `AnswerSwipe` and a place in `SwipeRules`.
- **Hiding with Undo (#18):** `BlockStore.block` hides at once and `unblock` takes it back on *Undo*; Stips hears of it (`StipsRepository.tellStipsHidden`) only after the message goes, through `tellStipsHiddenLater` on the app's scope, so leaving the screen doesn't lose it. Stips has no call to unhide a single item, which is why it waits.
- **Online (#19):** the green ring is Stips' `online` boolean (SPEC-04 §2.14); the app never guesses it.

## Swipes, messages, sorting and refreshing (v0.16)

- **One swipe (D-110):** [SwipeActions.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/SwipeActions.kt) has the engine: `rememberSwipeDrag` and `Modifier.swipeToAct(drag, onRight, onLeft)`, with `SWIPE_TRIGGER` (64 dp) and `SWIPE_FLING` (125 dp/s); how a release ends is `SwipeRules.release` (pure, `RulesV16Test`). Questions in lists use `SwipeActionsBox`; `AnswerCard` and the chat `Bubble` draw their own icons from `drag.rightProgress`/`leftProgress`. Change how swipes feel there, not in the screens.
- **Messages at the bottom (D-111):** screens use `SwipeAwaySnackbarHost` ([SwipeAwaySnackbar.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/SwipeAwaySnackbar.kt)), not Material's `SnackbarHost`. The drag is read on a box that doesn't move while the snackbar is drawn moved, so the speed is right; where it goes is `SwipeRules.snackbarExit`.
- **Defaults (D-112):** `SettingsStore.update` saves every setting, so a new default doesn't reach anyone who ever saved one. To move people still on an old default, add it to a migration like `v16DefaultChanges` and raise `DEFAULTS_VERSION`.
- **Sorting answers (D-113):** `AnswerSort` in [AnswerDisplay.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/AnswerDisplay.kt), kept in `QuestionUiState.sort`, so it lasts as long as the visit. Carets always count in Stips' order (`stipsOrder`), whatever is shown.
- **Refreshing tabs (D-115):** AppRoot marks a tab in `TabRefreshes` ([TabRefresh.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/TabRefresh.kt)) when the bottom bar switches to it, and the open tab when the app comes back (`ON_START` after `ON_STOP`). A screen joins with `RefreshOnEnter(route) { … }`; merge new items on top (`pollNew`) rather than reload, and skip when its view model loaded less than `AutoRefresh.FRESH_MS` ago. Pen pals' Live is Home's loop: `repeatOnLifecycle(RESUMED)`, `RateGuard.allowBackground()`, `AppSettings.liveDelayMs`; both share `liveIntervalSeconds`.
- **"?" icons (D-117):** use `QuestionIcon` (Components.kt), not `Icons.AutoMirrored.*.HelpOutline`: the auto-mirrored one turns around in right-to-left and reads backwards in Hebrew.
- **The Stips+ badge (D-116):** `BioPromo.has` decides, from the profile already loaded. Keep it off answers: it would cost a profile request per answerer.

## The DM page, notes, emoji codes and the bell's own count (v0.17)

- **Search and the shelf (#20):** in `ChatsScreen` (`ChatsScreens.kt`): the search is the list's first item; chats are matched locally (`ChatRules.matching`), people with `StipsRepository.searchUsers`, the same call as Home's. The shelf is `ChatRules.onlineShelf` over the chats loaded so far and the site's contacts (`StipsRepository.contacts`, `contacts.most_active`: everyone chatted with in about the last year, one call; v0.26, #53): the chats' people first, then the other contacts who are online; for someone in both, the newer word says, person by person (`ChatsUiState.onlineAt` keeps when each chat's page came, `ChatRules.onlineReadAt`; page 1 comes again with every new message, later pages only once). `ChatsViewModel.refreshContacts` asks with the list, on coming back and on pulling to refresh, and ChatsScreen every 30 s while it's on screen (`ChatRules.CONTACTS_EVERY_MS`, not within `CONTACTS_FRESH_MS` of the last, and not while `RateGuard` asks to slow down).
- **All the chats (build 30):** `messages.list` comes a page at a time (`{page}`), as the site's list reads it; until build 30 Stips+ read only page 1. `ChatsViewModel.loadMore` asks for the next page when the list is `PREFETCH_ROWS` from its end and stops at a page with no one new (`ChatRules.newOnPage`; that also stops it if Stips ever ignores `page`). Quiet refreshes put page 1 on top of what's loaded (`ChatRules.withFirstPage`); pulling to refresh starts again from page 1. Previews of the last message go through `ReplyRefs.preview` (no opening carets, one line) in the list, the widget and message notifications.
- **Notes to self (#20):** `ChatRules.isNotes(userId, myId)`; the screens branch on it (no ⋮, no person's card, `NotesAvatar`). Stips accepts and lists the chat with yourself (SPEC-04 §2.15). Phone notifications skip it already (`pickChats` ignores chats whose last message is your own); the widget leaves it out (`ChatsWidgetFeed.chatsOf(list, myId)`).
- **Stips' system account (#21):** `SpecialAccounts` entries with `official = true` get Stips' blue check through `Parsers.author` and `Parsers.profile` (`isOfficial`).
- **Emoji codes (#22):** [StipsEmoji.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/StipsEmoji.kt) reads `assets/stips_emoji.txt` once, off the main thread (`StipsApp.warmUp`). `Parsers.conversations` and `messages` and the sent message's echo call `inChat`; nothing else does, as on the site. To refresh the list from the site's bundle: `emojioneList` in its main script, the first of each entry's `unicode` codes, one line per name.
- **The bell (D-122–D-124):** see "Rows and the badge" above. Phone notifications about one question use the tag `question` and the question's id, so a newer burst replaces the last; `Notifier.clearUpdates` clears both tags.
- **Day headers (D-125):** `ChatRules.startsDay` and `dayKind`; `DayHeader` formats with the app's locale. "Today" is read again when messages change, not every second.

## The bell, bios, updates, link cards and tips (v0.18)

- **The bell's sentence (D-128):** `NotificationCategories.combinedText` rewrites the count in the newest answers sentence to the row's total (`countPhrase` knows Stips' number words); if Stips words it differently, it falls back to the newest sentence as is. Tapped phone notifications carry their ids (`Notifier.EXTRA_IDS`); `MainActivity.markTapped` passes them to `SeenNotifications.markHandled`. A team notice's phone notification carries the notice itself (`EXTRA_NOTICE_*`) and opens `TeamNoticeDialog` through `DeepLink.TeamNotice`. Both are trusted only with the install's tap key (`EXTRA_KEY`, prefs `notify_tap`): `MainActivity` is exported, so any app can start it with any extras. A new extra that changes what the app shows or stores should check `fromOwnNotification` too. AppRoot recomputes the badge from Stips' own last count (`stipsBellCount`), never from the badge.
- **Flowers (D-128):** draw them with `FlowerIcon` ([StipsFlower.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/StipsFlower.kt)), not `Icons.*.LocalFlorist`; its colors are `FlowerColors`.
- **Bios (D-129):** [BioText.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/BioText.kt) reads the quote line as the site does; `BioPromo.BIO_MAX` is Stips' limit.
- **Credit (D-132, D-142, D-143):** the creator's badge is an entry in `SpecialAccounts` with a `gradient` and `profileOnly`; `SpecialBadgePill` draws gradients as tinted pills. Profiles use `SpecialAccounts.badge`; anything by a name on content (answers, questions, chat cards) uses `contentBadge`, which leaves `profileOnly` badges out. The coffee link is `AppContainer.COFFEE_URL`.
- **The app's page (#24, D-133, D-144):** it lives in the owner's site repository, [EyalShimshi.github.io](https://github.com/EyalShimshi/EyalShimshi.github.io), folder `stips-plus/` (`index.html`, `style.css`, `app.js`, `icon.svg`), served by GitHub Pages at www.shimshii.com/stips-plus; the site's root is the owner's portfolio. Change it there; a push to that repository publishes it, and this repository's builds don't touch it. `app.js` asks GitHub's API for the release marked *latest* (since v0.23; then the newest `build-N` in the list) and links its APK, so test builds never reach the site; without an answer the button opens the Releases page. So keep the release names (see the next item) or change `app.js` with them. Its colors are the app's dark scheme from Stips green `#09C286`.
  - **DNS (done in v0.19):** Cloudflare, zone shimshii.com: `www` is a CNAME to `eyalshimshi.github.io` and the apex has GitHub Pages' four `A` (`185.199.108–111.153`) and four `AAAA` (`2606:50c0:8000–8003::153`) records, all **DNS only** (grey cloud); the mail records, `cinema` and the `mta-sts` ones are untouched.
  - **The certificate (D-147):** GitHub issues it only after its DNS check passes, and doesn't check again by itself. If HTTPS doesn't work an hour after a DNS change, remove the custom domain and add it back (Settings → Pages, or delete `CNAME` in one push and restore it in the next, once Pages has deployed).
  - **Owner, once:** in `EyalShimshi.github.io` → Settings → Pages, tick **Enforce HTTPS** (the certificate is there since v0.20). Optional but wise: your account's Settings → Pages → *Add a domain* → `shimshii.com`, with the `_github-pages-challenge-EyalShimshi` TXT record it shows, so no one else can claim the domain on GitHub.
- **Updates inside the app (#25, D-134, D-145):** [UpdateRules.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/UpdateRules.kt) (pure) and [AppUpdates.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/AppUpdates.kt). They rely on the workflows' names: tags `build-<run>` (releases) and `dev-<run>` (test builds, v0.23), the file `stipsplus-<run>.apk`, the release's name "Stips+ <version>" (" (test)" after it for test builds), and `versionCode` = the run number; change them together, and remember that 0.18–0.22 know only `build-<run>` and read only the newest 10 releases. *Update* opens `UpdateRules.downloadUrl` in the browser. **Don't bring back downloading or installing inside the app:** with `REQUEST_INSTALL_PACKAGES`, a `FileProvider` for the downloaded APK and an APK download (builds 31–32), Play Protect called Stips+ harmful. `RulesV20Test` and CI's *Check the permissions* fail if any of it returns. (The `FileProvider` v0.23 brought back shares pictures only, from `cache/shared/`; `RulesV20Test` keeps it to that folder.) **For Google Play:** set `UpdateRules.SELF_UPDATE = false`, since Play doesn't allow apps to update themselves.
- **Play Protect (D-145):** if it calls a build harmful again, first check what that build added (`git diff build-<old>..build-<new> -- app/src/main/AndroidManifest.xml`; CI's report lists the APK's permissions). To ask Google to review a verdict: upload the APK to [VirusTotal](https://www.virustotal.com), copy its SHA-256, and fill in the [Play Protect appeal form](https://support.google.com/googleplay/android-developer/contact/protectappeals) with the package name `io.github.eyalshimshi.betterstips`, the hash, and a short explanation (open source, the repository's link, what changed). Google doesn't reply; a cleared app just stops being flagged.
- **Backups and the intro (D-148):** backups carry the settings, never the session, the anonymous answers or the chats widget's copy (keep the three in [backup_rules.xml](app/src/main/res/xml/backup_rules.xml) and both sections of [data_extraction_rules.xml](app/src/main/res/xml/data_extraction_rules.xml); `RulesV20Test` checks them). Whether the intro was seen is `noBackupFilesDir/intro_seen` (AppRoot's `introSeen`), not a setting: anything in prefs comes back with a backup, and then a reinstall would skip the intro.
- **Share to chats and a message's menu (D-139, D-140):** [ShareActivity.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ShareActivity.kt) takes shared text (the manifest offers Stips+ for `text/plain` only) and starts `MainActivity` with `ShareActivity.ACTION_SEND_TO_CHATS`, which becomes `DeepLink.SendTo` and the route `Routes.sendTo(text)` ([SendToScreen.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/chats/SendToScreen.kt)). A message's *Forward* opens the same route. The rules are [ShareRules.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/ShareRules.kt) (pure): `MAX_RECIPIENTS` is 5 on purpose, to keep sharing from being a way to spam; keep it a constant, not a setting. A bubble's menu is in `Bubble` (ChatsScreens.kt): its four items are also its accessibility actions, so change them together.
- **Link cards and reply in private (D-136, D-137):** what a message's card is and what text it hides is [ChatLinks.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/ChatLinks.kt) (pure); the data is [LinkPreviews.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/LinkPreviews.kt); the cards and the composer's bar are `ui/chats/LinkCards.kt`. "Reply in private" is `LocalReplyInPrivate` (AppRoot), which opens `Routes.conversation(…, about = questionId)`; `ConversationViewModel.send` writes the link with `ChatLinks.withLink`. Its swipes are `QuestionSwipe.PrivateReply` and `AnswerSwipe.PrivateReply`; the answer's entry is in its menu list with `inMenu = false`, so only the swipe offers it.
- **Tips (#28, D-138):** [Tutorials.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/Tutorials.kt) keeps the counts; [Tutorial.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/Tutorial.kt) has `SwipeHint`, `SwipeHintEffect` and `TipPill`; `SwipeDrag.peek` does the slide. A new tip: a value in `Tutorials.Tip`, a trigger that checks `LocalTipsAllowed`, `due`, then `claim` just before showing (only once it's on screen), and `done` where the user does the gesture. Settings → About → *Show the tips again* resets them all, handy for testing. Each shows once (`TutorialRules.MAX_SHOWS`, D-149), and `tutorials` prefs stay out of backups so a reinstall shows them again; an update keeps them, so nothing comes back.

## The language, pinned chats, votes and missing pages (v0.21)

- **The app's language (#32, D-150):** [AppLanguage.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/AppLanguage.kt). From Android 13 it's `LocaleManager` (Android keeps the choice and recreates the screen); before 13, prefs `app_language` and `AppLanguage.wrap` in `StipsApp.attachBaseContext` and `MainActivity.attachBaseContext`. **A new language** needs its `values-xx/strings.xml`, a `Choice` (tag and its own name), and a `<locale>` in [locales_config.xml](app/src/main/res/xml/locales_config.xml); `RulesV21Test` checks the last two agree. The intro's first title is what the launch test looks for (`tools/launch_test.sh`); change both together.
- **Pinned chats (#33, D-151):** [PinnedChats.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/PinnedChats.kt) keeps them per account; the rules are `ChatRules.pin`, `unpin`, `freshPins` and `withPinned`. `MAX_PINNED` is 5 on purpose; keep it a constant.
- **Swipe choices are saved by name (#34, D-152):** removing an `AnswerSwipe` or `QuestionSwipe` value is safe, since `SettingsStore.enumOr` falls back to the default for a name it doesn't know; renaming one resets it for everyone who picked it.
- **Votes (#35, D-153):** `VoteButton` in QuestionScreen.kt; `voteUpColor`, `voteDownColor` and `voteScoreColor` share their colors (Components.kt).
- **Not found (#36, D-154):** Stips answers `API_ERROR_EOF` for anything missing. `errorMessage(error, notFound)` and `ErrorCard(…, notFound = …)` take the words to use; a new screen that loads one thing should pass its own (`error_not_found_question`, `_user`, `_answer`), else the default says "This page…". Where retrying can't help, show a `MessageCard` with *Go back*, as the question and profile screens do.

## The Unanswered category (v0.22)

- **Unanswered (#37, D-155):** `FeedQuery.unanswered` asks for New (`ask.new`) and `FeedRules.shows` keeps the questions with `answer_count` 0, in `FeedViewModel` (loads, the cached first page, Live). A load looks up to `FeedRules.UNANSWERED_PAGES_PER_LOAD` pages (4) when a page holds none, then ends the list, so a quiet hour can't spend the request budget. If Stips ever adds its own list of unanswered questions, use it in `StipsRepository.feedPage` and drop the filter. The chip is `UnansweredChip` in FeedScreens.kt; Home hides the hot shelf and the website-like sections while it's picked.

## Test builds, announcements, feeds and the profile photo (v0.23)

### Test builds and releases (#41, D-156)

- **A test build:** push to `main`. When CI passes, `dev-<run>` is on the Releases page within about 15 minutes. On your phone, Settings → About → **Test builds** on, and Stips+ offers each one (Home's card, or Settings → About → *Check now*). Installing a test build over a release (and back to a later release) works like any update: same key, higher number.
- **A release to everyone:** on GitHub's website, open [the Release workflow](https://github.com/EyalShimshi/stips-plus/actions/workflows/release.yml) → *Run workflow* → the build's number (empty: the newest test build) → *Run*. GitHub's mobile app may not offer *Run workflow*; the website works in the phone's browser too. It takes a minute: it downloads that test build's APK and publishes the very same file again as `build-<run>`, "Stips+ <version>", marked **Latest**, on the test build's commit, with its notes. Every Stips+ (0.18 on) offers it within a day, and the site's button points to it. It refuses a number that isn't a test build (CI deletes all but the newest 5, so release one before 5 newer ones pile up), one that's already released, and one older than the newest release (apps only move to higher numbers).
- **Why the newest 5:** 0.18–0.22 read only the newest 10 releases and take only `build-<run>`; with more test builds after it, the newest release would drop out of their sight. 0.23 reads 20, and takes `dev-<run>` only with *Test builds* on; between a test build and a release of the same number, it takes the release.
- **A hotfix for everyone:** push it (with `[skip launch]` if you asked to rush), then run Release with its number as soon as `dev-<run>` is published.
- **The release's notes are the test build's** (without its "Test build" line), and *What's new* in the app opens them. So before pushing the build you mean to release, write [RELEASE-NOTES.md](RELEASE-NOTES.md) for everyone: what changed since the last release, without steps meant only for you. To fix them afterwards: the Releases page → the release → ✏️ (Edit) → *Update release*; that changes no file and builds nothing.
- **To check a release:** the Releases page shows it on top, marked *Latest*; `https://www.shimshii.com/stips-plus` offers its APK; and an app with *Test builds* off offers it in Settings → About → *Check now*.

### Announcements (#41, D-157)

Edit [announcements.json](announcements.json) on `main` (the GitHub app or site is fine): newest first. Every Stips+ from 0.23 reads it within 3 hours of coming to the screen, and shows each new announcement once, as a dialog; Settings → About → *Last announcement* shows the newest one again. Its check (**Announcements** in Actions) runs at once and fails, saying why, if the file is wrong; the apps keep the last good file meanwhile. Editing it builds nothing.

```json
{
  "about": "…",
  "announcements": [
    {
      "id": "2026-12-feeds",
      "title": { "he": "פידים חדשים", "en": "New: feeds" },
      "text": { "he": "אפשר ליצור פיד מתגיות…", "en": "You can now make a feed of tags…" },
      "link": "https://www.shimshii.com/stips-plus/",
      "linkText": { "he": "לפרטים", "en": "Details" },
      "from": "2026-12-01",
      "until": "2026-12-31",
      "minBuild": 39,
      "maxBuild": 60,
      "channel": "all"
    }
  ]
}
```

- Only `id` and `text` are needed. `id` is any short text, never reused (an app that showed it won't show it again). `title`, `text` and `linkText` are either one text for everyone or `{"he", "en"}` (one may be missing; the other shows instead).
- `link` must start with `https://`; the button says `linkText`, or "Open". `from` and `until` are days, both included. `minBuild` and `maxBuild` are build numbers (an app's number is the last part of its version). `channel`: `all` (the default), `release` (apps without test builds) or `test` (apps with test builds on), handy to tell testers what to try.
- To take one down, remove it; an empty list (`"announcements": []`) takes them all down. Keep new fields optional: older apps ignore what they don't know, and that's what keeps every version from 0.23 reading every later file.

### Download counts (#42, D-158)

Settings → About → *Downloads* shows, only when you're signed in as Stips+'s creator (`SpecialAccounts.CREATOR_ID`), the sum of GitHub's `download_count` for every `stipsplus-<run>.apk` in the newest 100 releases, and the newest release's own count. They include updates, and a few downloads by CI's launch test (it installs the previous release first); there's no count of people, and nothing in the app reports anything.

### Feeds (#40, D-166)

- Code: [TagFeedRules.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/TagFeedRules.kt) (pure: limits, cleaning, storage, merging, share links, the ready-made feeds), [TagFeedStore.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/TagFeedStore.kt) (prefs `tag_feeds`, part of backups), [TagFeedViewModel.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/feeds/TagFeedViewModel.kt) and the rest of `ui/feeds/`. Stips takes one tag per request (`StipsRepository.feedPage` with a topic), so a feed is many requests: `TagFeedRules.MAX_TAGS` (15) is the owner's limit and `PARALLEL` (6, v0.24; all feeds together) keeps them within `RateGuard`'s budget; keep both constants, not settings.
- **The cache (v0.24, D-167):** [TagLists.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/TagLists.kt) keeps each tag's lists in memory and in `cache/tag_lists/` (Android may clear it; it's a cache), [TagListRules.kt](app/src/main/java/io/github/eyalshimshi/betterstips/util/TagListRules.kt) is every rule (pure, `RulesV24Test`). The numbers to tune are constants there: how often a tag is read again (`MIN_REFRESH_MS` 3 minutes to `MAX_REFRESH_MS` 12 hours, by the tag's pace; `HOT_REFRESH_MS` 30 minutes), what's kept (`KEPT_ITEMS` 150, `KEPT_HOT_PAGES` 5; `TagLists.MAX_BYTES` 40 MB), how long what's below a list's first page stays once the top is read again (`DEEP_KEEP_MS` 6 hours, `HOT_DEEP_KEEP_MS` an hour: answers change "unanswered only", and hot rounds move), and the waits for a tag Stips fails on (`BACKOFF_MS`: 30 minutes, 2 hours, 8 hours, a day). It relies on Stips' pages being 30 questions, full but for the last (`PAGE_SIZE`; measured): if Stips ever changes its page size, change it there. Lists are per account and safe filter, and signing out clears them.
- **A slow or failing tag:** a feed never waits for one; the feed names tags Stips failed on with nothing kept ("Stips couldn't read #…"). To see why, turn on expert mode: Settings → Diagnostics → Network log shows each `objectlist` with its time and code. #גמירות fails on Stips' side with the safe filter off (HTTP 500 after 15 s, measured 2026-11-17): nothing to fix in the app.
- **Preloading (D-168):** [FeedWarmer.kt](app/src/main/java/io/github/eyalshimshi/betterstips/data/FeedWarmer.kt), started and stopped by `MainActivity` as the app comes and goes; it reads only lists due, one every 1.5 s, while `RateGuard.allowWarmup` (30 of 40 left). If Stips ever limits the phone with feeds in use, raise `WARM_FLOOR` or the gap first.
- **The emoji picker (D-170):** [EmojiPicker.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/feeds/EmojiPicker.kt) shows `assets/emoji_picker.txt`, only what the phone can draw. When Unicode adds emoji (a new emoji-test.txt, about once a year): `curl -o emoji-test.txt https://unicode.org/Public/emoji/latest/emoji-test.txt`, then `node tools/gen_emoji_picker.js emoji-test.txt app/src/main/assets/emoji_picker.txt`; `RulesV24Test` checks every emoji in it stays whole in `TagFeedRules.cleanEmoji`.
- **Live in feeds is gone (D-169):** the old `feedsLive` preference is left unread on phones that had it.
- **The ready-made feeds** (`TagFeedRules.STARTERS`) use tags that Stips suggested (`item.tag_suggest`) when they were written; if Stips' tags drift, check them the same way and edit the list.
- **Share links** are `https://www.shimshii.com/stips-plus/feed/?v=1&n=<name>&e=<emoji>&s=<order>&w=<window>&u=1&t=<tag>&t=…&x=<left out>`. A new field must be optional; a different meaning needs `v=2`, with the app still reading `v=1`.
- **The site's part**, in the site repository: `stips-plus/feed/` (`index.html`, `feed.js`) shows a shared feed to someone without the app, and `.well-known/assetlinks.json` lets Android 12+ open those links in Stips+ without asking (`autoVerify`). It names the signing certificate's SHA-256 (`C0:11:8F:1A:…:52:1E:35:2C`, as in `status.md`'s `cert-sha256`); if the signing key ever changes, change it there too. To check: `https://www.shimshii.com/.well-known/assetlinks.json` must open as JSON, and on the phone, Settings → Apps → Stips+ → *Open by default* lists `www.shimshii.com` as verified.

### The profile photo (#46, D-159)

`StipsRepository.uploadProfilePhoto`: Stips' upload answers "success" even when it kept nothing (no session), so the app compares the photo's stamp (`extra.photostamp`) before and after, renews the session and tries once more. The avatar's square (`profile.set_thumbnail`) is measured on Stips' own copy, 300 px wide (`PhotoRules.LARGE_WIDTH`); if profile photos ever look shrunk or offset, measure `cdn.stips.co.il/photos/user_profile/l/<id>/<stamp>.jpg` again. A test on a real account changes its photo: keep the old one (the `l` copy and the square) to put it back.

### Smaller ones

- **Copy an answer (#38, D-161):** `AnswerSwipe.Copy`, in both swipe lists and the ⋮ menu; it copies `ReplyRefs.withoutReply` when the carets are hidden.
- **"You" and detaching anonymous items (#39, D-162):** it follows `meta.permissions.itemOwner` (`answer.isOwner`), the same as the site's own detach button; after `item.set_anonymous` Stips no longer calls the item yours, so the answers (or the question) read again lose "You" and editing.
- **Pictures (#43, D-160):** [ImageSharing.kt](app/src/main/java/io/github/eyalshimshi/betterstips/ui/components/ImageSharing.kt) copies the picture from Coil's disk cache to `cache/shared/` (older copies go after an hour) and shares it through the `FileProvider` `${applicationId}.files` ([shared_files.xml](app/src/main/res/xml/shared_files.xml)); never add another path to it. Picture links always show as links (v0.26); the viewer offers *Open in browser* when a picture can't be shown.
- **The layout's direction (#47, D-165):** `MainActivity` provides `LocalLayoutDirection` from the language shown (`TextUtils.getLayoutDirectionFromLocale`), since Android's own report went stale after switching back to the phone's language. Keep it if the way the language is applied changes.
- **New or topics (#44, D-163):** Home's switch is `NewHeader(topics, onTopics)`; the layout only picks its first side. *Profile photo and bio* in Settings uses `backToMyProfile` (AppRoot), which goes back to the profile Settings was opened from instead of re-selecting the Profile tab (whose saved stack is Settings itself).
- **Undo on messages (D-171):** `QuestionActions.togglePin` and `follow` (swipes) and the question page's `Following`/`NotFollowing` messages offer `swipe_undo` ("ביטול"); undoing calls the same action back without another message (`setPin`, `toggleFollow(announce = false)`). Add it only where the action can be put back exactly.
- **Your pins (D-172):** `StipsRepository.pins` announces every pin and unpin; `QuestionActions` (rows and hot cards: `isPinned`) and `TagLists` (the kept copies, `TagListRules.withPin`, which also rewrites the kept JSON) follow it. `QuestionMetaRow(pinned = …)` fills the pin.

## The privacy screen, the chats lock, voice notes and checkable APKs (v0.25)

- **The privacy screen and the chats lock (D-175, D-176):** the window's flags come from `PrivacyRules.window` and are applied in AppRoot. The lock is `ChatLock` (in memory), `ChatLockGate` around the `chats`, `conversation` and `send` routes, and `DeviceAuth` (Android's own prompt, no library). A new screen that shows chats goes inside the gate and into `Routes.LOCKED`. The chats widget leaves the text out while the lock is on; the switch calls `ChatsWidgetFeed.redraw`. `ChatLockGate` asks inside `withResumed`: a prompt shown before the screen is resumed (coming back from the background, or mid-slide) is cancelled by Android.
- **The sealed token (D-177):** `TokenVault` and `SealedText`. If a phone's keystore fails, the token is kept as before and the network log says "the keystore couldn't seal…". `TokenVault.open` tells `Lost` (the key gone or the text damaged: signed out, and the user signs in again) from `Unavailable` (the keystore didn't answer: asked once more, then the app opens signed out and keeps the token for the next start; the log says "the keystore didn't answer").
- **Voice notes (D-184):** if Vocaroo recordings stop playing, open one on `vocaroo.com` with the browser's developer tools, find the MP3's request, and compare its server, path and Referer with `Vocaroo.mediaUrls` and `Vocaroo.REFERER` (SPEC-04 §2.18). The page's script picks the server; search it for `MEDIA_MP3_FILE_URL`. `VoicePlayer` follows the screen that plays (`Spot`: its back stack entry and the activity). AppRoot's `screenShown` pauses it under another screen, `MainActivity.onStop` pauses it when the app is left, and its screen's end stops it; turning the phone does none of these, and the turned screen's row takes over in `register`. Since v0.26 (D-192) a row sits right below the line with its link: `Vocaroo.pieces` cuts the text and `TextWithVoiceNotes` draws it (reply pointers follow their piece, `targetsIn`); the question's folded text (`QuestionBody`) counts its 3 lines across the pieces.
- **Shared feeds (D-183):** a feed's link opens `FeedPreviewScreen`; in chats it's a card, from `ChatLinks.target`. The link is `TagFeedRules.shareLink`: change it only by adding parameters, since older apps read the same links.
- **Thanks (D-179):** `SpecialAccounts.THANKS` (About → Thanks) and the README's Thanks. A badge for someone who helped is an entry with `profileOnly = true`.
- **SECURITY.md (D-180):** keep it true whenever what the app stores or sends changes (a new server, a new file). Security reports come privately, through GitHub's private vulnerability reporting (the repository's Security tab → Advisories): answer there, fix it, and thank the reporter in the next notes if they'd like.
- **Checking an APK (D-181):** CI attests every test build. Anyone can check one with `gh attestation verify stipsplus-<run>.apk -R EyalShimshi/stips-plus`, or see the list at https://github.com/EyalShimshi/stips-plus/attestations. Each release's notes, the README, SECURITY.md and the site show the signing certificate's SHA-256 (`c0118f1a…352c`); if the signing key ever changed, update all of them.

## Search (v0.26)

- **The engine (D-186):** `StipsSearch.ENGINE` is the `cx` in the site's own script (`cse.js?cx=…`). If search stops finding anything, search on stips.co.il with the browser's developer tools open: the Network tab shows the `cx` the site uses now (in `cse.js` and `cse/element/v1`). If the site stopped using Google's search, the app's results show an error card; topics and people still work from the same bar (SPEC-06 R-24).
- **The page:** `app/src/main/assets/search.html`. Everything comes in its address (`StipsSearch.pageUrl`: the query, the engine, Google's sort, SafeSearch, the language and direction, pictures, dark, the colors as six hex digits, and the words for no results and the pager, "Page {page} of {pages}"). A new search or order comes through `window.stipsPlus.search(q, sort)`, which answers `true` when the page takes it; once Google's script failed (it didn't load, `render` threw, or nothing started within 20 s), it answers `false` and the app loads the page again. It answers only through its title: `loading:N`, `done:N`, `error:N`. Every CSS rule starts with `#results` (or `#pager`), since Google's own CSS uses ids too and a rule without one loses.
- **The rows (D-188):** Google's `ready` hook hands the page each result, and `row()` draws it as the app's question row from its fields (`titleNoFormatting`, `content` reduced to words and bold, `url`, `thumbnailImage`; SPEC-04 §2.19); a cover without a picture is the title's first letter. Google still draws the count, the hidden page numbers, the branding and any ads. Keep `mobileLayout: 'disabled'`: phones otherwise get Google's other layout. If Google renames a field, the rows lose that part (a picture, the words) before they break; check `ready`'s results in the console.
- **The order and the dates (D-188):** `StipsSearch.sortExpression` makes Google's `sort_by` from the chips: `date:d`, `date:a`, `date:r:FROM:TO`, or a range and an order. A new sort makes a new element (`make(sort)`, a new `gname`); Google sorts on its side. The page drops a sort its `SORT` pattern doesn't allow (`RulesV26Test` checks every one the app makes passes). The engine's sort key is set in Stips' engine; if dates stop sorting, the site's own "Sort by: Date" will show the same.
- **The pager:** the page's own buttons click Google's hidden `.gsc-cursor-page` links; `updatePager()` follows them (a MutationObserver) and hides the pager with one page. It goes before Google's branding.
- **The unfolding (D-189):** `searchBarMorph()` (`ui/search/SearchMorph.kt`) on Home's pill and on the search field; AppRoot's `SharedTransitionLayout` around the NavHost, and Home and Search give their `AnimatedContentScope` through `LocalScreenVisibilityScope`. `NavMotion`'s `homeToSearch()` and `searchToHome()` pick the unfolding while `Motion.search` is on. A new screen with a search bar needs the same two lines (the scope, and the modifier).
- **Trying the page on a computer:** it doesn't mind where it's served from. Run any static server, e.g. `npx http-server app/src/main/assets -p 8080`, and open `http://127.0.0.1:8080/search.html?q=כאב%20בטן&cx=009624935971197767024:h50bn5qyw4s&sort=date:d&safe=1&hl=iw&dir=rtl&img=1&dark=1&bg=101418&fg=e0e2e8&muted=c2c7cf&primary=9ecaff&onprimary=003258&surface=272a2f&outline=42474e&sc=3b4858&onsc=d7e3f7&prev=הקודם&next=הבא&pageof=עמוד%20{page}%20מתוך%20{pages}`. In the console, `stipsPlus.search('…', 'date:a')` does what the app does. The ads Google sends for Stips' site don't load elsewhere (403).
- **The WebView (`SearchPage`):** one per search screen, kept in its ViewModel, and moved into a new frame each time the results show (never left in an old one: the old frame belongs to the old activity). Never give it `addJavascriptInterface` (`RulesV26Test` fails on one). Any address the page opens, other than itself, goes through `StipsSearch.target` to AppRoot's link handler; nothing else loads in it. If Google changes how it counts a tap, add the new address form to `StipsSearch.target`, with a test.
- **The owner's picks (D-187):** the search screen with tabs and rows are the only ones; Settings → Home → Search keeps *Results open on* (`AppSettings.searchTab`).

## Data files

| File | What | Rule |
|---|---|---|
| `app/src/main/assets/search.html` | The question results page (v0.26): Google's search element for Stips' engine, results only, restyled in the app's colors | Search, above; `RulesV26Test` checks it |
| `app/src/main/assets/channels.json` | Channel snapshot (ids, Hebrew and English names, colors) | Refresh from `smartdata.get` RemoteConfig when channels change; the unit test checks it |
| `app/src/main/assets/emoji_picker.txt` | The feed emoji picker's list (v0.24): Unicode's emoji-test.txt, fully qualified, without skin tones, one group per line (Unicode License v3, its notice in the file) | Regenerate with `tools/gen_emoji_picker.js` (Feeds, above); `RulesV24Test` checks it |
| `app/src/main/assets/stips_emoji.txt` | EmojiOne 2.2.7's names and code points, as the site uses them in chats (#22; MIT) | `name hex-hex` per line, `#` comments; refresh only if the site's list changes |

## Quick local checks before pushing

From the playbook (Appendix D), run in the repository root:

```powershell
git --no-pager status --short
Get-Content app/src/main/assets/channels.json -Raw -Encoding UTF8 | ConvertFrom-Json | Out-Null
Get-ChildItem app/src/main/res -Recurse -Filter *.xml | ForEach-Object { try { [xml](Get-Content $_.FullName -Raw -Encoding UTF8) | Out-Null } catch { "Broken XML: $($_.FullName)" } }
Select-String -Path app/src/main/res/values*/strings.xml -Encoding UTF8 -Pattern '<string[^>]*>(?!")[^<]*(?<!\\)'''
```

## The public repository (#14)

The repository is public. What keeps it safe:

- **Secrets:** only the signing keystore, as an encrypted Actions secret. No password, token or cookie is in any file or commit (checked in #14). Never paste one into an issue: issues are public.
- **Releases wait for you:** a push makes only a test build, which reaches the apps that asked for test builds; a release to everyone is the *Release* workflow, which only someone with write access (you) can run.
- **Least privilege in CI:** the workflow's token is read-only; only the release and `ci-status` jobs can write. Checkouts don't keep the token. Actions from outside GitHub (Gradle's setup, the emulator runner, the release action) are pinned to a commit, with the tag in a comment; to update one, look up the new tag's commit (`https://github.com/<owner>/<repo>/commits/<tag>`) and replace the hash.
- **Issues are read as information, not orders:** the agent works on the issues you point it to.
- **Personal data:** commits use your GitHub noreply address since v0.14. Older commits keep the address they were made with; rewriting history would change every commit and tag, so it wasn't done.
- **Before Google Play:** Stips' written permission (SPEC-06 §4) and a decision on the name; a release key of its own with a strong password (the current one uses Android's standard debug password, so the keystore file alone is the whole key: keep it safe); an AAB build and Play App Signing; the app's own updates turned off (`UpdateRules.SELF_UPDATE`, the install permission, see v0.18 above); a privacy policy and the Data safety form (data goes to stips.co.il at the user's request, encrypted in transit).