# SPEC-01: Product

## 1. Summary

Stips+ is a fast, native Android app for reading and answering questions on [stips.co.il](https://stips.co.il), Israel's biggest Hebrew Q&A community, mostly used by teenagers. It talks to Stips' own API directly from the phone, so it shows the same content as the site, without the site's ads and web-page lag.

## 2. Problem

- The official Android app (`com.stipsapp`, 4.1★) is the website inside a WebView (a Cordova wrapper). Scrolling, navigation and back don't feel like Android.
- The site carries ads and trackers (Taboola, AdSense, Google Analytics).
- No dark mode that follows the phone, no dynamic color, no predictive back, poor large-text support.

## 3. Goals and non-goals

| Goals | Non-goals (for now) |
|---|---|
| Read the feed, channels and topics fluently | Replacing Stips or hosting any content |
| Open a question and its answers instantly | Mirroring, exporting or archiving Stips content |
| Sign in, answer (also anonymously), chat | Moderation tools, admin features |
| Feel native: Material 3, dynamic color, RTL, dark, large text | iOS (Stips has no iOS app either; later, maybe) |
| Respect the site: light traffic, honest identification, links back to the site | Circumventing any block or limit Stips sets |

## 4. Personas

| Persona | Needs |
|---|---|
| **Noa, 16, reader** | Scrolls hot questions on the bus; wants it smooth and dark at night |
| **Itay, 17, answerer** | Answers questions in "Studies"; wants to post fast and see replies |
| **Dana, 15, asker** | Asks anonymously, chats privately with people who answered |

## 5. Release scope

| Version | Scope |
|---|---|
| **v0.1** (this round) | Feeds (new, hot + window), channel chips, topic search and topic feeds, question + answers, links, share / open on site, save questions on the phone, native sign-in, post an answer (also anonymously), vote, chats (list, thread, send), profile (my questions, my answers), settings, about, crash catcher, timings |
| **v0.2** (owner feedback round) | Home with the top 5 hot questions and Live new questions; a compact question header with the cover behind the title and a collapsing title bar; the asker's link; pins; Get updates; answer links, editing and detaching; notifications (in-app, plus optional phone notifications); social profiles for everyone (credibility, graphs, flowered answers, thanks wall); profile photo and bio; Stips account settings; new screen motion |
| **v0.3** (issues #1–#4) | Fix the notifications crash and the "can't reach Stips" disconnects (network log, back-off, no false sign-outs); Live 2–30 s; ask a question; pen pals; report and block content; anonymous mode; flowers; thanks-wall writing; people search; own-question actions; image viewer; compact notifications and question meta; haptics |
| v0.4 | Issue #5: a request budget, a pause with one try a minute and a banner when Stips refuses; fewer requests per screen |
| v0.5 | Send the site's Referer, as the official app's calls do (D-49); budget at the official app's pace; Live from 5 s |
| v0.6 | The "Hot right now" home-screen widget (F-42) |
| v0.7 | Issue #6: live chats: online dots, a top bar with the other person, new messages every 3 s, compact bubbles with times on tap, history that loads by itself down to a summary card (F-12, F-43) |
| v0.8 | Issue #7: the launch crash since v0.6 fixed, and every release opened on an emulator before it's published; report and block in chats, a ↓ button for new messages (F-12), launcher shortcuts (F-44) |
| v0.9 | Issue #8: Home layouts and options, refresh by hand, a welcome screen, expert mode, the asker's label, verified accounts, seconds, settings in pages (F-45–F-49); the chats widget (F-50) |
| v0.10 | Easy reply and reply quotes (F-51, F-52), notifications that open at the new answer or the flowered one (F-53), moderators marked on answers (F-54); seconds only under a minute, no ⟳ beside "New questions" |
| v0.11 | Phone notifications that arrive: checks every few minutes while the phone is awake, one notification per chat, notifications that pop up, a status panel with fixes, and a one-time offer to turn them on (F-55); reply quotes keep the answer's text as written (F-52) |
| v0.12 | Easy reply and quotes in chats (F-56), DM settings (F-57), tapping the open tab goes back to the top (F-58); text with `<`, `>`, `&` or quotes shows as written; #9: chats no longer come back empty after reopening the app |
| v0.13 | "Unread" bars in questions and chats (F-59, F-60), notices from Stips' team in full (F-61), block screens (F-62), no easy reply on answers below 50 points (F-63), what the credibility points mean and when they'd reach more (F-64), messages need 5 flowers (F-65); #10: an answer's edit history (F-66), tapping the open tab reloads it (F-58), scores in green and red (F-67), a scroll button on threads (F-68) |
| Later | Per-app language, pinned shortcuts for single questions and chats |
| Public | Only after Stips' written permission (D-02) |

## 6. Functional requirements

| ID | Requirement | Pri | Acceptance criteria |
|---|---|---|---|
| F-01 | Home feed: **New** and **Hot** | P0 | Shows 30 questions per page; scrolling near the end loads the next page; pull to refresh |
| F-02 | Hot window | P0 | Now · Today · Week on Home; Week · Month inside a channel |
| F-03 | Channel chips on Home | P0 | "All" + 6 channels with their colors; picking one filters the feed in place |
| F-04 | Topic search and topic feeds | P1 | The search screen takes a word and opens that topic's questions (since v0.26 as a row under it, and "#word" on the Search key, F-140); tapping a topic chip opens it too; `+` in topics works ("C++") |
| F-05 | Question screen | P0 | Cover, title, body, topics, asker, time, channel; all answers with author, time, score, flower; tinted by the channel |
| F-06 | Rich text basics | P1 | URLs are tappable; question and answer text can be selected and copied |
| F-07 | Share and open on site | P0 | Share sends `https://stips.co.il/ask/<id>`; "Open on Stips" opens the browser |
| F-08 | Save questions | P1 | A bookmark on the question screen; Profile → Saved lists them, newest first; stored only on the phone |
| F-09 | Native sign-in | P0 | Email + password; errors in plain words; the password is never stored; the session survives app restarts; sign out clears everything |
| F-10 | Post an answer | P0 | Signed in: a composer under the question; "Answer anonymously" switch; send shows progress in the button; the new answer appears; the site's spam rule (no letter 3× in a row) is checked first |
| F-11 | Vote on answers | P1 | Up/down when signed in; the score updates at once; tapping the same vote again clears it |
| F-12 | Chats | P1 | Signed in: conversations (name, photo with the online dot, last message, time, unread count); a thread with compact bubbles (tap shows the time, long-press copies); send a message; earlier messages load by themselves while scrolling up, down to a summary of the other person at the start (#6); ⋮ → report them or block their messages, with *Unblock* in place of the composer while blocked; a ↓ button with a count of new messages while reading older ones (v0.8) |
| F-13 | Profile | P1 | Signed in: photo, nickname, points; My questions, My answers. Signed out: an invitation to sign in. Always: Saved, Settings |
| F-14 | Settings | P0 | Colors (dynamic color, accent, theme, pure black), interface (images, animations), performance, about |
| F-15 | About and disclaimer | P0 | Version, license, source link, report link, "An independent app, not affiliated with Stips" |
| F-16 | Crash catcher | P0 | After a crash, the next launch offers Copy details / Report on GitHub / Close; nothing sent automatically |
| F-17 | Open Stips links | P2 | Question, profile and messages links open in the app: from other apps (when the user allows it in Android settings), from phone notifications and from links inside answers |
| F-18 | Timings | P1 | The question screen shows "Loaded in 0.4 s"; Settings → Performance lists recent timings |
| F-19 | Instant start | P1 | The last-seen first page of the Home feed shows at once on launch, then refreshes |
| F-20 | Notifications | P1 | A bell on Home with an unread badge opens Stips' notification list (newest first, unread highlighted, tap opens the question or profile); Chats shows an unread badge; optional phone notifications (opt-in; every few minutes while the phone is awake since v0.11, F-55) |
| F-21 | Ask a question | P1 | Three steps like the site: question (10–120, details ≤2000, anonymous nickname, link), 1–5 tags (suggested and typed), a cover from Stips' gallery (skipped for YouTube links); the daily cap is respected; the new question opens after posting |
| F-22 | Home: hot first | P0 | The top 5 hot questions as large cards in a snapping row (with "See all"), then the New feed; a **Live** chip makes new questions appear by themselves every 30 s while Home is on screen |
| F-23 | Compact question header | P0 | Title, meta and tags take at most half the screen; the cover is a background the title fades out of; the body is clamped with "Show more"; scrolling collapses the header into a top bar that shows only the question title |
| F-24 | Pins | P1 | A pin with the pin count on every question; signed in, tapping pins or unpins on Stips; Profile lists pinned questions |
| F-25 | Get updates | P1 | A bell on the question turns updates on or off; answering turns them on unless the composer's "Get updates" chip is off |
| F-26 | Answer links, editing, detaching | P1 | The composer can attach one link (a dialog, like the site); your answers have Edit (while Stips allows it) and Detach from my account (with confirmation) |
| F-27 | Profiles | P0 | Tapping a name or photo opens that user's profile: photo, questions · answers · flowers, bio, badges, age, account age, the credibility gauge, Answers/Questions/Flowers graphs for 26 weeks, answers that got a flower, the thanks wall. Signed in, the Profile tab is your own profile |
| F-28 | Thanks wall | P1 | Paged messages with the writer's photo and name; on your own wall each message has Delete (with confirmation). Since v0.26 their links open and voice notes play (#52, D-190) |
| F-29 | Profile photo and bio | P1 | On your profile: a camera button picks a photo (system picker), which is straightened, cropped square and uploaded; "Edit bio" saves the text on Stips |
| F-30 | Account settings | P1 | Safe mode (saved on the account), Profile photo and bio, and links to the site's account details, password, contact, rules, about and account deletion; Sign out |
| F-31 | Motion | P1 | Screens slide over each other (the old one drifts back); tabs fade through; predictive back follows the finger; everything respects the Animations switch |
| F-32 | Live rate (#4) | P1 | 2–30 s, set in Settings or by long-pressing the Live chip; the data cost is shown as it changes |
| F-33 | Reliable connection (#3) | P0 | No sign-out on errors; HTTP 429/403 explained and backed off; a stalled connection never blocks every request; the app recovers without a network change |
| F-34 | Network log (#3) | P1 | Settings → Diagnostics shows recent requests and events; copy, share or report on GitHub; no private data. Since v0.27 with expert mode, on the developer's account only (D-208) |
| F-35 | Report and block (#4) | P1 | ⋮ on questions, answers and pen-pal posts: report (5–500 characters), hide the item, hide everything from the user; Settings → Hidden content removes all blocks |
| F-36 | Anonymous mode (#4) | P1 | The masks on Home or Settings: 30 min, 1/2/4/8/24 h or until turned off; everything posted meanwhile is anonymous; an anonymous answer makes the next one on that question anonymous by default |
| F-37 | Pen pals (#4) | P1 | A tab with the board (pull to refresh, paging), tap to message the author, post with the site's rules (5 flowers, cooldown, 255 characters, ages 13–21), report, hide, delete your own |
| F-38 | Image viewer (#4) | P2 | Question covers (⋮ → View image) and profile photos (tap) open full screen at the largest size, with pinch and double-tap zoom |
| F-39 | Compact meta and notifications (#4) | P1 | Under questions: the asker at the start, answers/pins/time as symbols at the end; notifications in uniform two-line rows, new ones highlighted in their own section |
| F-40 | Tactile editing (#4) | P2 | Editing an answer puts the cursor at the end and opens the keyboard; toggles, votes, sending and sliders give haptic feedback |
| F-41 | More from the site (#4) | P2 | Send flowers (the asker), write on thanks walls, find people from Home's search, edit/delete/detach your own question, thanks wall first on profiles |
| F-42 | Home-screen widget | P2 | "Hot right now" lists up to 10 hot questions (rank, title, answers and pins) in the wallpaper's colors (Android 12+) or the app's accent, with the system's corner radius. Tapping a question opens it in the app, the title opens the app, ⟳ refreshes. It shows the list the app last loaded, and by itself asks Stips at most every 30 minutes (Android wakes it hourly), within the request budget. Settings → Updates → Home-screen widget asks the launcher to place it |
| F-43 | Live chats (#6) | P1 | The chat's top bar shows the other person's photo, name and online status, and opens their profile. An open chat checks for new messages every 3 s; the unread badges every 10 s while the app is open; the chats list updates when they change. Every visit starts with all bubble times folded. An opened notification stops being highlighted at once |
| F-44 | Launcher shortcuts | P2 | Touching and holding the app icon offers *Hot* (the full hot list) and *Chats*; each opens its screen, also from a cold start and when pinned to the home screen |
| F-45 | Home your way (#8) | P1 | Three layouts: *Hot, then new* (the default), *Like the website* (hot cards, then today's questions by topic; a topic's heading opens it) and *New only*; 3, 5 or 10 hot cards from now, today or this week; channel chips on or off; the tab the app opens on; the order of a question's answers. Pull to refresh on a question |
| F-46 | Welcome (#8) | P1 | The first launch after installing offers sign-in or *Continue as a guest*; updates, links and shortcuts skip it |
| F-47 | Expert mode (#8) | P2 | Off: no network log or load times. On: Diagnostics, load times, ids, and *Server details* (the fields read and Stips' JSON, copyable) on questions, answers and profiles. Since v0.27 only on the developer's account; for everyone else its switch isn't there (D-208) |
| F-48 | Who's who (#8) | P1 | "שואל השאלה" / "שואלת השאלה" on the asker's answers, also anonymous ones; a blue check and outline for organizations and Stips' own account; Stips' highlighted names, profile backgrounds and custom badges; age and numbers hidden where Stips hides them |
| F-49 | Exact times (#8) | P2 | Under a minute, times show seconds, corrected to Stips' clock; *Count the seconds* makes them tick |
| F-50 | Chats widget | P2 | Up to 10 latest chats (name, last message, time, unread count) on the home screen; a tap opens the chat. It follows the unread count and the Chats screen; its copy stays on the phone |
| F-51 | Easy reply (v0.10) | P1 | Swiping an answer to the right (or ⋮ → *Reply*) starts a reply to it: the draft opens with the carets that point to it ("^^", "4^") and a line break, and a bar above the composer says who it's to, with ✕. After posting, the carets are corrected if answers came in between, while Stips allows editing. A setting turns it off. Since v0.27 also while editing your answer, to the answers above it; the bar shows whom it already replies to (D-195) |
| F-52 | Reply quotes (v0.10) | P1 | Answers that point up with carets show the answer they reply to as a quote (author, two lines) above their text; a tap goes there and lights it up. The text stays as written, with every pointer tappable (v0.11). Settings turn the quotes off, or hide the opening carets. Carets in double quotes ("^") are plain text (v0.27, D-197) |
| F-53 | Notifications open in place (v0.10) | P1 | A notification about new answers opens its question at the first new one; one about a flower, at the user's answer that got it; the answer lights up for two seconds (new answers get an "unread" bar instead since v0.13, F-59). From the bell and from phone notifications |
| F-54 | Moderators on answers (v0.10) | P2 | "נאמן סטיפס" / "נאמנת סטיפס" (and senior moderators) by the name on their answers, as on their profiles. A setting turns it off |
| F-55 | Phone notifications that arrive (v0.11) | P1 | New answers, flowers, thanks and messages reach the phone within minutes while it's in use (every 1, 2 or 5 minutes; 2 by default), and about every 15 minutes otherwise; they pop up. One notification per chat, with who wrote and what; tapping opens the chat. A status panel in Settings shows the last check and what holds checks back (Android's notification settings, restricted background use, battery saving), with *Check now* and *Send a test*. Signed-in users are offered, once, to turn them on and to let Stips+ run in the background |
| F-56 | Easy reply in chats (v0.12) | P1 | As on answers: swipe a message to the right to reply; the draft opens with the carets and a bar says to whom. The count is checked again, with new messages fetched, just before sending (Stips can't edit messages). Messages that point up show the one they reply to as a quote; their text stays as written. Chat-only switches |
| F-57 | DM settings (v0.12) | P1 | A ⚙ at the top of the chats list and of every chat opens the chat options in one sheet: easy reply, quotes, hiding their carets, phone and message notifications, Android's sound settings for messages, the chats widget. Also a page in Settings |
| F-58 | Back to the top (v0.12) | P2 | Tapping the open tab (Home, Pen pals, Chats, Profile) scrolls it back to the top, and since v0.13 (#10) reloads it at the same time |
| F-59 | Unread answers (v0.13) | P1 | A notification about new answers opens the question with a thin "N unread answers" bar above the first new one (no glow; a flower notification still glows). A refresh, the user's own answer, or opening the question again removes it |
| F-60 | Unread messages (v0.13) | P1 | A chat opens with a thin "N unread messages" bar above the first unread message, near the top when they fill the screen; reopening the chat or writing in it removes it |
| F-61 | Notices from Stips' team (v0.13) | P1 | A removed question or answer, a report's outcome and team notes say who they're from, show the team's words in a box and the credibility points taken; a tap shows them in full with the user's credibility now and, for a removal, how to appeal. Phone notifications are titled "Stips' team" |
| F-62 | Block screens (v0.13) | P1 | When Stips blocks the account, or it has under 30 credibility points, a full screen says why and until when (Stips' reason and end date, or 30 − points days; below 20 for good), with *Continue reading*, *Contact Stips*, *Stips' rules* and *Sign out*; once per run and again when Stips refuses an action |
| F-63 | Easy reply needs editing (v0.13) | P1 | Below 50 credibility points easy reply on answers is off (Stips allows no editing), and Settings says why; reply quotes and chats' easy reply stay |
| F-64 | Credibility, explained (v0.13) | P1 | The gauge shows Stips' rating and how fast it rises; a tap shows what the points allow, a slider for "when will the points reach N" (a date, or a range from 90), the milestones ahead, Stips' table, and on one's own profile the senior answerer and moderator goals |
| F-65 | Messages need 5 flowers (v0.13) | P2 | Below 5 flowers (moderators exempt) a chat shows the site's explanation instead of the composer |
| F-66 | Edit history (#10, v0.13) | P1 | An edited answer says "· edited" after its time; it and ⋮ → *Edit history* open every version, newest first, with who edited it (the answerer, a moderator, Stips) and when |
| F-67 | Scores in color (#10, v0.13) | P2 | An answer's score is green above zero and red below |
| F-68 | Scroll button on threads (#10, v0.13) | P2 | A small round button goes down to the last answer; once the question's header has folded away it turns into "back to the top". Hidden when the thread fits on the screen |
| F-69 | Pen pals, simpler (#12, v0.14) | P2 | A pen-pal post only opens a chat with its writer; your own keeps *Delete* |
| F-70 | The asker's nickname (#12, v0.14) | P2 | On an anonymous question asked under a nickname, the asker's anonymous answers show that nickname |
| F-71 | Gentle jumps (#12, v0.14) | P1 | A reply's quote or carets light up what they point at without moving the list when it's in sight, and move it the least otherwise |
| F-72 | No emojis where Stips drops them (#12, v0.14) | P1 | Questions and answers leave emojis out as they're typed, with a line saying why; chats keep them |
| F-73 | Bio links and "I use Stips+" (#12, v0.14) | P2 | Links in bios open; your profile offers to add a line with the app's Google Play link below your bio |
| F-74 | Special accounts (#12, v0.14) | P2 | Stips' creator has a badge by his name on his profile, questions and answers; the list is in the code |
| F-75 | Settings rethought and an intro (#12, v0.14) | P1 | Settings in three groups with summaries and pictures; a first-run intro to choose the look, Home and replies, then sign in; shown again from About |
| F-76 | Pictures from links (#15, v0.14) | P1 | imgbb links and image files open in the app's zoomable viewer, as they were uploaded (#54, v0.26); attached ones show as links too (D-191) |
| F-77 | Export a thread (#16, v0.14) | P2 | ⋮ → *Export thread*: Markdown or JSON, copied or shared |
| F-78 | Notifications in categories (#13, v0.15) | P1 | The bell's list: category chips, a summary of what's new, Stips' team's notices pinned until opened, sections by day, long-press *Mark as read* and *Stop updates*; optional titles and photos; one phone channel per category |
| F-79 | Animation presets (#18, v0.15) | P1 | Full (with short transitions), Less (no screen transitions, the rest faster), None, or each kind chosen |
| F-80 | Swipe actions (#18, v0.15) | P1 | Questions in lists swipe both ways (pin and report by default, each configurable); answers swipe left too (nothing on others' by default, edit on your own) |
| F-81 | Swipes that feel right (v0.16) | P1 | Questions, answers and chat messages run their swipe past a short line or on a flick, as Material's lists do |
| F-82 | Swipe messages away (v0.16) | P2 | Any message at the bottom goes at once when swiped down or sideways |
| F-83 | Sort answers in the question (v0.16) | P1 | Default (Stips' order), newest first, most or least upvotes; for that visit only |
| F-84 | Pen pals Live and tabs that refresh (v0.16) | P1 | New posts come in by themselves; Home, Pen pals and Chats refresh when entered and when the app comes back |
| F-85 | Stips+ badge (v0.16) | P2 | Profiles whose bio says they use Stips+ show a badge |
| F-86 | Search on the DM page (#20, v0.17) | P1 | Find a chat by name, or anyone on Stips; a tap opens the chat |
| F-87 | Who's online, on the DM page (#20, v0.17) | P1 | A sideways shelf: notes to self, then the people of recent chats who are online, the most recent first; since v0.26 also the rest of the account's contacts from the last year who are (#53, D-193) |
| F-88 | Notes to self (#20, v0.17) | P1 | The chat with yourself, shown as notes: no report or block, no person's card, never notified |
| F-89 | Stips' system account (#21, v0.17) | P2 | "מערכת סטיפס" gets Stips' blue check |
| F-90 | Emoji codes in chats (#22, v0.17) | P2 | `:name:` codes from older apps show as emoji, as on the site |
| F-91 | A bell that knows what's new (v0.17) | P0 | The badge shows new notifications even when other apps on the account read them first; so do phone notifications |
| F-92 | Updates per question, and days in chats (v0.17) | P1 | A question's updates are one row in the bell and one phone notification; chats show the date above each day |
| F-93 | One sentence per question in the bell (#27, v0.18) | P1 | "התקבלו 6 תשובות חדשות לשאלה: …" with the total, in the bell and on the phone; flowers in Stips' colors; older notifications load as you scroll; a tapped phone notification is read; a team notice opens in full |
| F-94 | Bios as on Stips (#29, v0.18) | P2 | Up to 1000 characters, centered; a last line in `~tildes~` shows as the quote under it |
| F-95 | Moderator marks, checked daily (#31, v0.18) | P2 | Always on; a new moderator shows within a day |
| F-96 | A calm refresh (#30, v0.18) | P2 | After pulling to refresh, rows change in place instead of sliding over each other |
| F-97 | Credit (#26, v0.18) | P2 | The creator's badge; a line at the bottom of Settings and on the intro's last page |
| F-98 | The app's page (#24, v0.18) | P1 | www.shimshii.com/stips-plus: what Stips+ is, in Hebrew and English, and the newest build to download |
| F-99 | Updates inside the app (#25, v0.18) | P1 | Once a day GitHub is asked for a newer build; Home offers it, and *Update* opens it in the browser, which downloads it (v0.20; until then Stips+ downloaded and installed it itself) |
| F-100 | Share → Stips+ (v0.18) | P2 | A Stips link shared from any app opens in Stips+. Replaced by F-104 in v0.19 |
| F-101 | Link cards in chats (v0.18) | P1 | A question or profile link in a message shows as a card; on its own line, the card takes its place |
| F-102 | Reply in private (v0.18) | P1 | From a question's ⋮ menu, or a swipe: a chat with the asker (or answerer) about the question |
| F-103 | Tips (#28, v0.18) | P2 | Small hints about the swipes, Live's options and notes to self, each once (v0.20; three times before), not after updates; a reinstall shows them again |
| F-104 | Share to chats (v0.19) | P1 | Text shared from any app goes to up to 5 chats at once (a fixed limit): notes first, recent chats, a search for anyone; plain text only |
| F-105 | A message's menu (v0.19) | P1 | A long press on a message: *Reply*, *Copy*, *Forward* (to up to 5 chats) and *Share* (other apps) |
| F-106 | Bigger flowers (v0.19) | P2 | The flower on a flowered answer and in the send-a-flower button are as big as the answerer's photo |
| F-107 | The creator's badge on his profile only (v0.19) | P2 | Not by his name on answers, questions or chat cards |
| F-108 | Buy me a coffee (v0.19) | P2 | A button by the credit at the end of Settings |
| F-109 | Trusted by Play Protect (v0.20) | P0 | Stips+ doesn't ask to install apps or download them, so Play Protect has no reason to call it harmful; CI checks every APK for it |
| F-110 | The intro on reinstalling (v0.20) | P1 | After uninstalling, installing again shows the intro, with the settings Android's backup brought back already chosen; never the old sign-in |
| F-111 | The app's language (#32, v0.21) | P1 | The intro's first step and Settings → Appearance pick the phone's language, Hebrew or English; it applies at once |
| F-112 | Pinned chats (#33, v0.21) | P1 | A long press pins a chat on top of Chats, up to 5; pinned chats stay on top even before their page loads |
| F-113 | Your own answer's swipes are real (#34, v0.21) | P2 | No *Delete* among them: Stips detaches answers, it doesn't delete them |
| F-114 | The vote you gave, clear (#35, v0.21) | P1 | The picked arrow is green or red on a tint, whatever the score |
| F-115 | Missing pages say what's missing (#36, v0.21) | P1 | A user, a question, an answer or another page that doesn't exist is named as such |
| F-116 | Unanswered questions (#37, v0.22) | P1 | A category on Home, first after All: the newest questions no one has answered yet; Live adds new ones |
| F-117 | Copy an answer (#38, v0.23) | P1 | *Copy text* in an answer's ⋮ menu and as a swipe choice; *Select all* takes just that answer |
| F-118 | "You" on your answers; detach anonymous ones (#39, v0.23) | P1 | Your answers say "You", anonymous ones too, and so do quotes of them; anonymous answers and questions can be detached, after which they aren't yours |
| F-119 | Your feeds (#40, v0.23) | P1 | A Feeds tab: feeds of up to 15 tags each (New, Hot or Mixed; tags left out; unanswered only), read tag by tag as you scroll; ready-made ones; a long press on a #tag adds it; Settings → Feeds: on Home, manage, share as a link (Live in feeds until v0.23) |
| F-120 | Test builds and releases (#41, v0.23) | P1 | Every change is a test build first, offered only to apps that ask for test builds; the owner releases one to everyone by hand |
| F-121 | Announcements (#41, v0.23) | P1 | The owner can tell every Stips+ from 0.23 something: a pop-up once, and the latest in Settings → About |
| F-122 | Download counts (#42, v0.23) | P2 | Stips+'s creator sees how often it was downloaded |
| F-123 | Pictures from links (#43, v0.23) | P1 | The viewer copies and shares the picture, shares its link, opens the browser (an attached picture link was just *Show image* until v0.26, D-191) |
| F-124 | New or topics, from any layout (#44, v0.23) | P1 | A *New \| Topics* switch under the hot questions; *Profile photo and bio* in Settings opens your profile |
| F-125 | Share a question's link (#45, v0.23) | P2 | Sharing a question sends its link only |
| F-126 | Change your profile photo (#46, v0.23) | P1 | Pick a photo, place it in a circle, save; the app checks that Stips kept it. Stips refused it until v0.27 (D-199) |
| F-127 | The language switch keeps the direction (#47, v0.23) | P1 | Back to the phone's language, the app stays right-to-left in Hebrew |
| F-128 | Feeds open at once (v0.24) | P1 | A feed shows its kept questions at once and brings in what's new behind them; a tag Stips can't read never holds it up, and is named; New and Mixed switch without waiting |
| F-129 | Feeds preloaded (v0.24) | P1 | While the app is open, feeds are brought up to date with requests to spare, so even the first look is ready |
| F-130 | Any emoji for a feed (v0.24) | P2 | A picker in the app's style with every emoji the phone has, by group, recent ones first |
| F-131 | Undo after a pin or updates (v0.24) | P1 | Pinning, unpinning and turning updates on or off say so with *Undo* |
| F-132 | Your pins on the card (v0.24) | P2 | A question you pinned shows a filled pin in the accent color, in lists, hot cards and its page |
| F-133 | Links in pen-pal posts (v0.24) | P1 | Links in a post open: pictures (imgbb) in the viewer, Stips links in the app, the rest in the browser; tapping the post elsewhere still opens a chat |
| F-134 | The privacy screen (v0.25) | P1 | Settings → Privacy and safety: hide Stips+ in recent apps, and block screenshots and screen recordings |
| F-135 | The chats lock (v0.25) | P1 | The Chats tab, every chat and sending to chats open with the fingerprint, face or screen lock, and lock again after the time chosen away; the chats widget hides the messages meanwhile |
| F-136 | The token sealed (v0.25) | P1 | The sign-in token is kept encrypted with a key Android's keystore keeps |
| F-137 | Voice notes (v0.25) | P1 | Vocaroo links in questions, answers, chats and pen-pal posts play in the app in rows like WhatsApp's voice messages, loading only on ▶; since v0.26 each row is right below its link, and thanks walls have them too (D-192) |
| F-138 | Shared feeds as cards and pages (v0.25) | P1 | A feed's link is a card in chats, and opens the feed itself with its questions and *Add to my feeds* |
| F-139 | Trust you can check (v0.25) | P1 | SECURITY.md, a clearer disclaimer, every APK's provenance and its signing certificate, the thanks |
| F-140 | Search questions (#51, v0.26) | P1 | Home's bar opens the search screen, unfolding from it (D-189). Words find questions with Stips' own search engine, drawn as the app's rows with their photos (D-188); Google orders them by relevance, newest or oldest, and keeps a time span or a custom range; a tapped question opens in the app, and Back finds the results as they were. As you type: the questions, the topic, topics Stips suggests and people; the empty screen shows recent searches (a long press deletes one). Results open on the tab Settings picks: Questions, Topics or People (D-187) |
| F-141 | Drafts in chats (#57, v0.27) | P1 | A message typed in a chat and not sent is there again when the chat opens, with its reply and the question it's about; Chats shows "טיוטה:" ("Draft:") and its words in place of the last message. On the phone only, per account; sending clears it, signing out forgets all (D-196) |
| F-142 | Remove your profile photo (v0.27) | P1 | Your profile's camera button → *Remove photo*, after a confirmation (D-199) |
| F-143 | A question's edit history (v0.27) | P1 | An edited question's ⋮ → *Edit history*, or a swipe in lists: every version newest first, with its title, words, topics and link, who edited it and when (D-200) |
| F-144 | Answer drafts (v0.27) | P1 | An answer typed and not posted is there again when the question opens, with its link, its anonymous switch and its replies. On the phone only, per account; posting clears it, signing out forgets all (D-201) |
| F-145 | Two easy replies (v0.27) | P1 | With a reply started, swipe another answer and hold for a second (a ring fills around ↩) to reply to both; a quick swipe switches the reply (D-202) |
| F-146 | Reply from a message's notification (v0.27) | P1 | The notification shows the sender's photo, *Reply* (typed in the shade) and *Mark as read*; with the chats lock on, the phone asks to unlock first (D-203) |
| F-147 | Mark a chat unread (v0.27) | P1 | Hold a chat → *Mark as unread*: a dot by it, and on the Chats tab, until it's opened or marked read (D-204) |
| F-148 | Export a chat (v0.27) | P2 | A chat's ⋮ → *Export chat*: all of it as a text file like WhatsApp's, sent to any app (D-205) |
| F-149 | YouTube, Spotify and Pinterest links (v0.27) | P1 | YouTube and Spotify links in chats, attached to questions and answers, and in the text of questions, answers, pen-pal posts and thanks walls (right below the line with the link) get a card with the picture and title, and open their apps; Pinterest pictures open in the viewer (D-206, D-207) |
| F-150 | The Stips+ mark and "+" (v0.27) | P1 | An invisible mark at the start of your bio tells other Stips+ users you use it (Settings → Privacy → *Show I use Stips+*, on); a small "+" by Stips+ users' names. Next to Stips++'s block, never in its way (D-211, D-212) |
| F-151 | Likes and dislikes apart (v0.27) | P2 | Settings → Questions and answers (and the intro): each answer's arrows with their own numbers instead of one score (D-213) |
| F-152 | What Stips++ users post (v0.27) | P1 | Their emoji names show as emoji, their repeated letters as letters, their GIFs and stickers as moving pictures; never sent by Stips+ (D-214 to D-216) |
| F-153 | Stop updates from the shade (v0.27) | P1 | A question's notification: *Stop updates* and *Mark as read*; a flower's or a thanks message's: *Mark as read* (D-218) |
| F-154 | Home's whole-page switch (v0.27) | P1 | In "רק חדשות" and "כמו באתר", the switch at the top: the new questions, or the hot questions and today's topics (D-219) |

## 7. Non-functional requirements

| Area | Requirement |
|---|---|
| Speed | Cached feed visible < 300 ms after launch; a network feed page < 1 s on 4G |
| Size | APK < 10 MB |
| Data | About 10 KB per feed page and 2 KB per question's answers (plus images, which can be turned off) |
| Privacy | No analytics, ads or trackers. Network calls only to stips.co.il, cdn.stips.co.il, images.unsplash.com, the sites SECURITY.md lists (updates, search, and the picture, voice-note and media links a person opens or sees), and the user's own browser/share targets |
| Security | HTTPS only; session token in app-private storage and excluded from backups, as are the anonymous answers and the chats widget's copy; no permission to install apps (v0.20, D-145) |
| Accessibility | 48 dp targets, labels on icon buttons, 200% text, TalkBack reads rows as one sentence |
| Locale | Hebrew (RTL) and English; content direction follows the text |
| Respect | User-initiated requests, plus small checks while the app is open (unread counts every 10 s; the bell's first page when Stips counts more and every minute on Home; new messages every 3 s in an open chat) and four opt-in ones (Live, phone notifications, the two widgets; SPEC D-24…D-26, D-51, D-53, D-67, D-122); honest User-Agent `StipsPlus/<version> (Android; unofficial)` |

## 8. Backlog (beyond v0.2)

- Pinned shortcuts for a single question or chat ("Add to home screen").
- Follow topics as shelves on Home.

## 9. Assumptions

- Stips keeps its current API (`objectlist`, `omniobj`, …) stable enough; parsing is tolerant so small changes don't break the app.
- Account calls behave as the website's code shows (SPEC-04 §2.3); they're verified on the owner's device in this round.
- Stips doesn't object to a private, personal-use client while permission is pending.
