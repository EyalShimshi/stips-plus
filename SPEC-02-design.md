# SPEC-02: Design

*Applies [DESIGN-PHILOSOPHY.md](DESIGN-PHILOSOPHY.md). Vocabulary mapping: **item** = question · **artwork** = the question's cover (or a monogram) · **hero screen** = the question screen · **now surface** = none in v0.1 (a reply in progress may become one later).*

## 1. Principles for this app

1. **Reading first.** Text is the content. Generous line height, comfortable margins, nothing competes with the question.
2. **One tap to the question.** Rows open the question; secondary actions sit in the top bar.
3. **The site stays one tap away.** "Open on Stips" everywhere content appears; we're a better window, not a replacement.
4. **Calm chrome, colorful content.** Channels bring their own colors; the rest follows the wallpaper.

## 2. Design system

| Token | Value |
|---|---|
| Color | Dynamic color (Android 12+). Fallback seed: Stips green `#09C286`. Accent presets: `#09C286` (default) + the 8 presets of DESIGN-PHILOSOPHY Appendix A |
| Scheme generator | DESIGN-PHILOSOPHY §2.2 in CIELAB (`ui/theme/SchemeGenerator.kt`), tone table from Appendix A |
| Channel tint | A question in a channel uses a scheme generated from the channel's first gradient color |
| Pure black | Dark mode option; surfaces from Appendix A |
| Type | Roboto (platform), M3 type scale; Hebrew falls back to the platform's Hebrew font |
| Shapes | Search pill 28 dp · cards 20 dp · grouped settings 24/4 dp, 2 dp gaps · covers: squircle, 28% corners |
| Spacing | 4 dp grid; 16 dp screen margins |
| Icons | Material Symbols (outlined; filled = selected), from the Compose icon set |

## 3. Information architecture

```mermaid
flowchart TD
  Home[Home: hot cards + new feed] --> Q[Question]
  Home --> Hot[All hot questions]
  Home --> Topic[Topic feed]
  Home --> Notif[Notifications]
  Notif --> Q
  Notif --> User[User profile]
  Q --> Topic
  Q --> SignIn[Sign in]
  Q --> User
  Chats --> Conv[Conversation]
  Chats --> SignIn
  Profile[Profile: my profile] --> SignIn
  Profile --> Mine[Pinned / My questions / My answers]
  Profile --> Saved
  Profile --> Settings
  Profile --> Q
  User --> Conv
  User --> Q
  Mine --> Q
  Saved --> Q
  Topic --> Q
  Hot --> Q
```

## 4. Navigation and adaptive layout

- **Bottom bar:** Home · Feeds (v0.23) · Pen pals · Chats · Profile (icons with labels; filled icon when selected; Chats shows the unread count). It hides on inner screens, sliding away. Tapping the open tab scrolls it back to the top (v0.12, D-78) and reloads it, its pull-to-refresh spinner showing (v0.13, D-89).
- **Back:** system back and predictive back everywhere; the top bar's back arrow mirrors in RTL.
- **Motion (D-32):** a new screen slides in from the end over the current one, which drifts a quarter of the way toward the start; Back reverses it. Tabs fade through (out 90 ms, in 210 ms). During the predictive back gesture the screen follows the finger toward the edge it was swiped from, and the screen below slides in from a quarter away. The *Animations* switch turns all of it off.
- **Deep links:** `https://stips.co.il/ask/<id>` opens the question, `/profile/<id>` the profile, `/messages` the Chats tab. The same links work from phone notifications and inside answers.
- **Widths:** phone-first (compact). Rail and two-pane layouts are backlog items.

## 5. Screens

### 5.1 Home

```
┌──────────────────────────────────────┐
│ ( 🔍 Search Stips              ) 🔔² │  pill + notifications bell with badge
│ (All) (✨Unanswered) (● Music) (● Stu…│  channel chips, scroll; Unanswered (v0.22)
│ Hot right now                See all │
│ ┌────────────────┐ ┌───────────      │  5 cards, 280×196 dp, snap scroll
│ │ cover photo  1 │ │ cover…          │  rank badge, dark gradient,
│ │ Title over the │ │                 │  white title on the photo
│ │ photo, 3 lines │ │                 │
│ └────────────────┘ └───────────      │
│ New questions           (● Live)     │  Live chip: pulsing dot when on
│ ▢  Is my pendant nice? Paid 1000 ₪…  │  56 dp cover · title, 3 lines
│    3 answers · 2 pins · 5 min · Mendy│
│               …                      │
└──────────────────────────────────────┘
```

- Pull to refresh reloads both. The next page of New loads near the end; "That's everything" at the end. (v0.9 had a small ⟳ beside "New questions" while Live was off; v0.10 removed it.)
- **Live** (off by default, also in Settings): every 30 s while Home is on screen, new questions slide in at the top (items animate into place).
- **Layouts (v0.9, D-59), in Settings → Home and reading:** *Hot, then new* (above, the default) · *Like the website*: the hot cards, then today's questions in sections, each under a heading with a thin rule ("#topic ›" opens the topic; a list's title is plain), loading more while scrolling, with no New list and no Live · *New only*: the chips and the New list. Also: 3, 5 or 10 hot cards; hot from now, today or this week (the title follows: "Hot today"…); the chip row on or off.
- First launch with nothing cached: skeleton cards and rows. Later launches: the last-seen page at once.
- Errors replace the list only when nothing is shown: "Can't reach Stips right now." + *Retry*. Otherwise a snackbar with *Retry*.
- **A newer Stips+ (v0.18, D-134):** above everything, a primaryContainer card with ⟳: "Stips+ 0.18.32 is out", a line (it downloads from GitHub, then Android asks to confirm), and *What's new* · *Later* · *Update* (filled). While downloading, "Downloading… 42%" and a bar; when ready, *Install*. *Later* hides it until the next build. **Since v0.20 (D-145):** *Update* opens the APK in the browser, which downloads it; the line reads "Your browser downloads it from GitHub. Open the file, and Android asks you to confirm the update." No progress bar or *Install* any more.
- **After pulling to refresh (v0.18, D-131):** the rows change in place; only Live and the entry check slide new ones in.
- **Tips (v0.18, D-138):** as Home shows, the first question in sight slides most of the way right, with a dark pill over it ("Swipe right: Pin or unpin"), back, then left; afterwards a pill under the Live chip, "Long-press Live to choose how often it checks". Each once, unless it's used first (three times at most until v0.20, D-149).
- **Unanswered (v0.22, D-155):** the chip row reads *All* · *Unanswered* · the channels. *Unanswered* is Stips+'s own category, so it has no channel's color dot: a ✨ and a 1 dp outline in Stips+'s colors (green → blue → purple, toned for the theme, as Stips+'s badge), and the usual secondaryContainer when picked. One category at a time, as the channels. Picked, Home is just the list: no hot shelf (and no sections in the website-like layout), "Unanswered questions" over it with the Live chip, newest first, only questions with no answers; Live adds new ones on top. More load as you scroll; when a few pages of New hold none, "That's everything for now". Empty: "No unanswered questions right now". Hiding the chip row returns to *All*.
- **New or topics (v0.23, D-163):** under the hot cards, in every layout, a segmented *New \| Topics* switch heads the list: *New* is the list above (with the Live chip after it), *Topics* today's questions in sections as in the website-like layout. The layout picks which one Home opens on (*Hot, then topics (like the website)*, Hebrew exactly "חמות, ואז נושאים (כמו באתר)", opens on *Topics*); a switch keeps its side until the layout changes.
- **The whole page's switch (v0.27, D-219):** in *Like the website* and *New only* the switch moves to the top, under the chips, 8 dp from them, and changes everything below it: *Hot and topics* ("חמות ונושאים": the hot cards, then today's questions in sections) or *New* (the New list alone, the Live chip after the switch). Each layout's own side comes first: *Hot and topics \| New* for the website-like one, *New \| Hot and topics* for New only. *Hot, then new* keeps the switch under the hot cards, as above.
- **Feeds on Home (v0.23, D-166):** with Settings → Feeds → *Show my feeds on Home*, your feeds follow *Unanswered* in the chip row, before the channels (plain filter chips with their emoji and name; the feeds icon when a feed has no emoji). Picked, Home is that feed's list, as with *Unanswered*: no hot shelf or switch, the feed's name over it (Live in feeds until v0.23; since v0.24 it opens from what's kept, as in the Feeds tab).
- **Announcements (v0.23, D-157):** as the app opens, a new announcement is a dialog: a 📣 icon, its title (or "From Stips+"), its text (links tappable), *Got it*, and *Open* or its own button text when it has a link. Once each; not over the intro, the blocked-account screen or a team notice, nor when a link or notification opened the app.
- **Search (v0.26, D-186 to D-189):** the pill opens the search screen, which unfolds from it, to find questions, topics and people: "Search Stips" (5.12).

### 5.2 Question (compact hero)

```
┌──────────────────────────────────────┐
│ ←                     📌3  🔔  ⤴  ⋮  │  pin+count · updates · share · more
│░░░░░░░░ cover photo, cropped ░░░░░░░░│  the photo is a background,
│░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░░│  slight parallax on scroll
│▒▒ Is my pendant nice? Paid 1000 ₪… ▒▒│  title fades out of the photo
│ ◯ Mendy · 5 min · Studies · 3 pins   │  (surface gradient at its bottom)
│ #money #prices · 🔗 example.com      │  compact tags · the asker's link
│ Body text, 3 lines…        Show more │  clamped
├──────────────────────────────────────┤  ≤ half the screen until here
│ 3 answers                            │
│ ┌──────────────────────────────────┐ │
│ │ ◯ Anonymous · 24 min    🌸   ⋮   │ │  ⋮ on your own answers:
│ │ Answer text…                     │ │    Edit (while allowed) · Detach
│ │ 🔗 Source                         │ │  the answer's link
│ │ ▲ 4 ▼                            │ │
│ └──────────────────────────────────┘ │
├──────────────────────────────────────┤
│ (Anonymous) (🔗 Add link) (🔔 Get updates) │  composer chips
│ [ Write an answer…          ] (➤)    │
└──────────────────────────────────────┘
```

- Scrolling down collapses the header into a top bar that shows only the question's title (fade and slide, on a surface that tints as it fills). The cover is clipped to the header over a solid surface, so it never shows past the header while it drifts (#4).
- The meta row: the asker (photo + name, cut with "…") at the start; 💬 answers, 📌 pins and 🕒 time at the end. Feeds and hot cards use the same row.
- ⋮ in the top bar: Open on Stips, View image (full screen, zoom), Photo credit; on your question Edit, Detach, Delete; on others' Report, Hide, Hide everything from this user. Each answer has its own ⋮ (yours: Edit, Detach, Delete; others': Report, Hide, Hide everything from this user). The asker sees *Send a flower* on eligible answers.
- The composer's options are three short chips (Anonymous · Link · Updates) that fit without sideways scrolling; editing puts the cursor at the end and opens the keyboard.
- Without a cover the header is tinted surface; nothing else changes.
- *Add link* opens a dialog with one field ("Paste the link here"); the link's page title becomes its name, as on the site. One link per answer.
- Editing an answer reuses the composer with a banner "Editing your answer" and Cancel.
- Signed out, the composer is a tonal button: *Sign in to answer*; pin and updates lead to sign-in.
- Tinted with the channel's scheme when the question has a channel.
- Not found (`API_ERROR_EOF`): "This question was deleted or doesn't exist." + *Go back*. Since v0.21 (D-154) every screen names what it couldn't find: a profile "This user doesn't exist, or their account was deleted." + *Go back*; a chat the same; an answer's edit history "This answer was deleted or doesn't exist."; anything else "This page was deleted or doesn't exist."
- **v0.9:** pull down to reload the question and its answers (the spinner comes down below the top bar). The asker's own answers carry a small tertiary pill, "שואל השאלה" / "שואלת השאלה", after the name. Verified accounts (organizations, Stips' own) show a blue ✓ after the name, and their answers a thin blue outline. Answers follow the chosen order (as on Stips, newest, oldest, most votes); since v0.16 it's picked in the question (below). In expert mode: an id line under the hero and under each name, *Server details* in the ⋮ menus, and the load time at the end.
- **v0.10, replies (D-68, D-69):** dragging an answer from left to right slides it after the finger, revealing a ↩ that grows in; past 64 dp a haptic tick, and letting go starts a reply (the card springs back). The composer then shows a bar (start-side primary stripe, ↩, "Replying to Dana", her first line, ✕) and the draft opens with "^^" and a line break, cursor at the end, keyboard up. ⋮ → *Reply* does the same. An answer that points up shows, between its header and its text, one to three quotes: a rounded box tinted with 8 % primary, a 3 dp primary stripe on the start side, the author in primary labelMedium and two lines of their text in bodySmall; a tap scrolls there. The text below stays as written (v0.11): every pointer in it, at the start or further on, is bold primary and tappable. *Hide the carets* (Settings, off by default) leaves out the opening ones that the quotes show.
- **v0.27, replying while editing (D-195):** editing your answer, the reply bar sits under the "Editing your answer" banner: it shows whom the answer already replies to, if it opens with a pointer, and a swipe (or ⋮ → *Reply*) on an answer above it changes that, the pointer counted from your answer's place. Answers below yours don't slide for a reply while you edit. Carets in double quotes ("^") are plain text, never bold or tappable (D-197).
- **v0.27, two replies and drafts (D-201, D-202):** with a reply started, holding a swipe on another answer fills a 40 dp ring (primary, 2.5 dp) around the ↩ over 1 second, easing in and out (slowly at first, fastest midway, settling at the end; CSS's ease-in-out since dev-52), then the phone ticks and the answer is added: the composer shows a reply bar for each (two at most), each with its own ✕, and the draft opens with both pointers, each on its own line. Let go before the ring fills and it's a plain swipe, which switches the reply. The answer's ⋮ has *Reply to this too* (the reply-all arrow) while one reply is started. An answer being written is in the composer again when the question opens, with its link chip, its anonymous switch and its reply bars.
- **v0.27, the question's edit history (D-200):** an edited question's ⋮ has *Edit history* (⟲), which opens the same tall sheet of version cards answers have, newest first: each with *Now* / *Earlier version* / *Original*, "Edited by the asker / a moderator / Stips" and when, then the title (titleMedium), the words, the topics and the link. It's a swipe choice for lists too.
- **v0.27, media cards (D-206):** an attached YouTube or Spotify link has its card right below the link: a 12 dp rounded box on a 7 % tint of the text color, 8 dp in; the picture (80 × 45 dp for a video, 45 dp square for Spotify, 8 dp corners) with ▶ (♪ for Spotify) in a 22 dp dark circle on it; then the title in titleSmall semibold, two lines, and "channel · YouTube" or "Song · Spotify" in labelMedium at 70 %. Until the title comes, it says what it is ("Video", "Song") and the site. A tap opens the app. Since dev-52 (D-207) a YouTube or Spotify link in the question's or an answer's text has the same card right below the line with it, as a voice note does (the link stays); in the folded question, once its line shows; three at most per text.
- **v0.10, notifications and moderators (D-70, D-71):** opened from a notification, the screen scrolls the first new answer (or the user's flowered one) to just below the folded top bar, and its card breathes: its surface goes to primary container and back twice over two seconds. A moderator's name is followed by a pill in Stips' purple (tonal, 14 % container) with a 12 dp shield: "נאמן סטיפס" / "נאמנת סטיפס", or "נאמן בכיר" / "נאמנה בכירה".
- **v0.13, the "unread" bar (D-80):** for new answers the breathing gave way to a thin band right above the first new one: full card width, primary container at 85 %, 8 dp corners, "N unread answers" centered in labelMedium semibold. The jump puts the band just under the folded top bar. It folds away (shrinks and fades) after a pull to refresh or the user's own answer. A flower notification still breathes. Below 50 credibility points, swiping and ⋮ → *Reply* are gone (D-85).
- **v0.13, #10:** an edited answer's time line reads "5 min · edited", the word in primary; it (or ⋮ → *Edit history*, with a ⟲ icon) opens a tall sheet of version cards, newest first: the current one on primary container, earlier ones on surfaceContainer, each with *Now* / *Earlier version* / *Original* in primary labelLarge, "Edited by the answerer · 2 h" (or "Posted · …"), the text and its links (D-88). Scores are green above zero and red below (D-90). A small secondary-container FAB at the bottom end (16 dp in) shows ↓ and goes to the last answer; once the header has folded away the arrow turns half a turn (300 ms) and goes back to the top; it fades and scales in and out with the thread's scrollability (D-91).

- **v0.16 (D-113):** by "N answers", an assist chip (sort icon, the current order's name, ▾) opens a menu: *Default* · *Newest first* · *Most upvotes* · *Least upvotes*, the current one checked. Another order fills the chip (secondaryContainer). Each visit starts in *Default*.
- **Swipes (v0.16, D-110):** answers and chat messages swipe as questions in lists do: past 64 dp (chats 56), or a flick.
- **v0.18:** the top bar's ⋮ starts with *Reply in private* (💬) when the asker isn't anonymous or you (D-137); the left swipe on someone's answer can be set to it too. Moderator pills always show (D-130). Tips (D-138): opening a question with answers, the first answer in sight slides right a little with "Swipe right to reply" over it; after posting an answer, it slides left with what that swipe does ("Swipe left: Edit answer").
- **Votes (v0.21, D-153):** the arrows are 40 dp circles in 48 dp touch targets. The one you picked is green (up; `#188038`, dark `#81C995`) or red (down; error) on an 18 % tint of it, whatever the score's sign, and pops to 1.3× and back as you pick it (with moving elements on); the score turns bold once you voted. TalkBack reads each arrow as a toggle, checked when it's yours. **Apart (v0.27, D-213):** with *Likes and dislikes apart* on, the score gives way to a number after each arrow (labelLarge, in its arrow's color, onSurfaceVariant at 0; bold on the side you voted), 10 dp between them: ▲ 12 ▼ 3. TalkBack reads "12 liked", "3 disliked".
- **Stips+ users (v0.27, D-212):** a "+" after the name, as big as the name, in Black weight and the accent color, 2 dp after it (after the blue check when there is one); TalkBack reads "Uses Stips+". The same after a chat's name in its top bar and in Chats.
- **Other apps' GIFs (v0.27, D-216):** where a post's "גיף: …" line and link were, the GIF itself: 240 dp wide in its own shape (0.4 to 2.5 wide to tall; square on surfaceContainerHigh while it loads), 16 dp corners, moving; a sticker 120 dp, 8 dp corners, no background. A broken one shows a broken-picture icon. A tap opens the viewer. With images off, an assist chip with a picture icon and its title instead, which opens it.
- **Your answer's swipe (v0.21, D-152):** the left-swipe choices for your own answer are *Nothing*, *Edit answer*, *Detach from my account* and *Edit history*; *Delete* is gone (Stips doesn't delete your answers, it detaches them). The ⋮ menu offers *Delete answer* only where Stips' own permissions allow it.
- **v0.23:** every answer's ⋮ has *Copy text* (⧉; "Answer copied"), and it's a left-swipe choice too (D-161). Your answers show a small **You** pill after the name (secondary container; Hebrew "אתה" or "את" by your gender), anonymous ones as well; quotes of them read "You" ("You · Anonymous") (D-162). *Detach from my account* is offered for your anonymous answers and question too, with their own confirmation. A long press on a #tag (haptic tick) opens *Add #tag to a feed* (D-166). An attached picture link (imgbb and others) is only *Show image* until its picture fails to load, then the link (D-160); since v0.26 it's always the link, with the link icon, and a tap opens the viewer (D-191). Sharing the question sends only its link (D-164).
- **The picture viewer's ⋮ (v0.23, D-160):** over the picture, top end: *Copy image*, *Share image*, *Share image link* (the link as attached, for picture links) and *Open in browser*; for question covers and profile photos too.
- **v0.24:** a question you pinned has its pin in the meta row filled, in the accent color (D-172): in lists, on Home's hot cards (in inversePrimary when the accent is too dark for the photo's fade) and on the question's page; the count follows a pin made by a swipe. Swiping a pin, an unpin or updates off, and the updates switch here, say so with *Undo* ("ביטול") on the message, which puts it back quietly (D-171).
- **Voice notes (v0.25, D-184):** a Vocaroo link in the question's text or an answer's is a row under the text. It has a 40 dp circle on a 14 % tint of primary: ▶, ⏸, a spinner while loading, or ⟳ after a failure. Once loaded, a 4 dp bar with a 6 dp thumb runs from the start side (a tap or a drag seeks). Under it, "Voice recording" or "0:12 / 1:05" in labelSmall, with "Vocaroo" at the end. A 1×/1.5×/2× chip appears once it plays, and ⋮ offers *Open on Vocaroo*, *Copy link* and *Share*. Since v0.26 (D-192) each row is right below the line with its link, which stays (also when it's the whole text: the link, then the row); two on a line share it; in the question's folded 3 lines, a row shows once its line does. A recording attached as the link shows the link, then its row. Nothing loads before ▶. One plays at a time; it keeps playing as it scrolls away, and pauses when the screen is left. While it plays the screen stays on.

### 5.3 Chats

```
┌──────────────────────────────────────┐
│ Chats                              ⚙ │
│ ( 🔍 Search people to write to     ) │  v0.17 (#20): chats by name at once,
│  (🔖me) (◉A) (◉B) (◉C)  →            │  people on Stips after 400 ms; a tap
│  Your…   Yael  Omer  Dana            │  opens the chat; Back clears it
│ ◉ Yael              14:02        (2) │  unread badge in primary; ◉ = the green
│   Thanks for the answer!             │  online dot, as on profiles (#6)
│ ◯ Omer              Yesterday        │
│   ok                                 │
└──────────────────────────────────────┘
```

The list updates by itself when the unread count changes (checked every 10 s while the app is open) and on returning from a chat. Pulling it down also makes sure the session is alive (#9). The top bar's ⚙ (tune) opens **DM settings** (v0.12, D-76): a sheet with *Replies* (easy reply, show what messages reply to, hide the carets), *Notifications* (phone notifications; while on, message notifications and Android's sound and pop-up settings) and the chats widget. Settings has the same page.

**Search and the shelf (v0.17, D-119):** the first row is a search field shaped as Home's. While it has text, the list makes way for *Chats* (whose person's name matches) and *People* (Stips' people search, eight at most, not already in *Chats*), or "No one by that name". Under the field, a sideways shelf of 58 dp circles with names under them, as Instagram's: **notes to self** first (the user's photo with a bookmark), then the people of recent chats who are online now, in the list's order (the most recent at the start: the right in Hebrew), then (v0.26, D-193) the rest of the account's contacts who are, in the order Stips gives them.

**Notes to self (v0.17, D-118):** the chat with yourself is listed as *Notes to self*, with the bookmarked photo, no "Me:" before the last line and no unread badge.

**Every chat (build 30, D-126):** older chats load page after page as the list nears its end (a small spinner at the very bottom while there may be more; *Retry* if a page failed). Each row's last line leaves out the carets a reply opens with, and (v0.18) a Stips link on a line of its own.

**Drafts (v0.27, D-196):** a chat with a message being written shows, in place of its last line, "טיוטה:" ("Draft:") in primary, medium weight, then the draft's words on one line, without its opening carets; the time, pin and unread badge stay. In search's *Chats* too.

**Mark as unread (v0.27, D-204):** the long-press menu has *Mark as unread* after *Pin*, or *Mark as read* on a chat that's unread or marked (not for notes to self); TalkBack offers the same. A chat marked by hand shows a 10 dp dot where the count would be, in the badge's color, and the Chats tab's icon a dot when it shows no count.

**Tip (v0.18, D-138):** under the shelf, a dark pill: "The first circle is your notes to self, a chat only you see", until the circle is tapped.

**Pinned chats (v0.21, D-151):** a long press on a chat (its haptic tick) opens a small menu on it: *Pin* (📌 filled) or *Unpin* (📌 outlined); TalkBack offers the same as an action. Pinned chats come first, the latest pin on top, each with a 16 dp filled pin in onSurfaceVariant by its time (beside the unread badge when there is one). Up to 5: a sixth gets "You can pin up to 5 chats" at the bottom. A pinned chat whose page hasn't loaded yet shows as it last looked, without the online dot or unread count, until its page or a new message brings it. In search, pinned chats show their pin too.

Signed out: an invitation card — "Sign in to see your chats" + *Sign in*.

**Chats lock (v0.25, D-176):** with *Lock chats* on, the tab shows a 48 dp lock in primary, "Chats are locked" (titleLarge), "Open them with your fingerprint, face or screen lock…" and *Unlock* (filled, with a fingerprint icon). Android's prompt opens at once. The same screen, with ←, covers a chat and *Send to…*.

### 5.4 Conversation

```
┌──────────────────────────────────────┐
│ ←  ◉ Yael                         ⋮  │  photo with the green online dot; tap → profile
│      Online now                      │  only while they're online; ⋮ → Report Yael,
│         ╭──────────────╮             │  Block / Unblock messages (v0.8)
│         │   ◉ (72 dp)  │             │  at the very start (no more history):
│         │     Yael     │             │  photo, name, status, credibility ·
│         │ Credibility… │             │  answers · flowers, time on Stips,
│         ╰──────────────╯             │  "View profile"
│    This is where your conversation…  │
│  ┌──────────────┐                    │  theirs: start side, surfaceContainerHigh
│  │ hi, saw your…│                    │  same sender: 2 dp apart, otherwise 10 dp
│  └──────────────┘                    │
│  14:05                               │  the time shows only after a tap
│                   ┌───────────────┐  │  mine: end side, primaryContainer
│                   │ thanks!       │  │  long press: a menu (v0.19)
│                   └───────────────┘  │
│                               (↓)²   │  scrolled up: jump to the newest; the badge
├──────────────────────────────────────┤  counts their messages since (v0.8)
│ [ Message…                 ] (➤)     │  blocked: "You blocked messages from Yael."
└──────────────────────────────────────┘  + Unblock, in place of the composer
```

Earlier messages load by themselves as the top comes into view; there's no "Load earlier" button (#6). Every visit starts with all times folded. The chat asks for new messages every 3 s while it's on screen, and not while their messages are blocked.

**Report** is a dialog with the site's five reasons as radio buttons (spam or ads; sexual messages or offers; insults; suspicious questions about personal details; something else), then an optional details field. **Block** asks first; unblocking doesn't.

**Replies (v0.12, D-75):** as answers (§5.2): dragging a bubble from left to right slides it after the finger with a ↩ growing in on the left; past 56 dp a haptic tick, and letting go starts a reply. Above the box: a bar with a start-side primary stripe, ↩, "Replying to Yael" (or "Replying to your message"), the first line, ✕. A message that points up shows, inside its bubble above the text, a quote: a 3 dp primary stripe, the author ("You" for one's own) in primary labelMedium, two lines in bodySmall, on a 7 % tint of the bubble's text color; quote and text share the wider width. A tap on the quote, or on a pointer in the text, scrolls there, and that bubble breathes toward tertiary container for two seconds. ⚙ in the top bar opens DM settings, as in the list.

**Unread (v0.13, D-81):** the same band as in questions, "N unread messages", sits right above the first message that was unread on opening. When the unread ones fill more than the screen, the chat opens with the band 48 dp below the top and the ↓ badge counting them; otherwise at the newest. Writing a message folds it away; it's gone on the next visit. **Below 5 flowers** (D-87), not a moderator: a bar with a 🌸 and the site's words ("שליחת מסרים פתוחה למשתמשים בעלי 5 פרחים ומעלה. כרגע יש לך N פרחים…") takes the composer's place.

**Days (v0.17, D-125):** above each day's first message, a small centered surfaceContainerHigh pill with the day: *Today*, *Yesterday*, the weekday within the week, else "9 November", with the year when it isn't this one. It sits above the "unread" band when both fall on one message.

**Notes to self (v0.17, D-118):** the title is *Notes to self* with the bookmarked photo, not tappable, without "online" and without ⋮ (nothing to report or block). At the very start, instead of the person's card: the photo, *Notes to self* and one line about what it's for (no card). The box says *Note…*. Every bubble is the user's own.

**Emoji codes (v0.17, D-121):** `:name:` codes from older apps show as the phone's emoji, here and in the list.

**Link cards (v0.18, D-136):** a message with a link to a Stips question shows, above its words (under any reply quote), a card on a 7 % tint of the bubble's text: the question's cover (44 dp squircle), its title in two lines, "asker · 5 answers". A profile link: the photo, name and special badge, then "badge · Credibility 93 · 1,204 answers · 85 flowers" (counts left out when Stips hides them). While loading, the kind ("Question on Stips") and the short link with a small spinner; when Stips has nothing there, "This question isn't available". A tap opens it in the app; a long press opens the message's menu (v0.19). A link on its own line isn't repeated in the words.

**Reply in private (v0.18, D-137):** opened from a question, the chat opens with the keyboard up and, above the box, a bar like the reply bar: a ? icon, *About the question* and its title, ✕. The message can be sent with or without words.

**Drafts (v0.27, D-196):** what was typed and not sent is in the box again when the chat opens, the cursor at its end, without opening the keyboard; its *About the question* bar too, and its reply bar once the message it replies to is on the first page.

**Export (v0.27, D-205):** the top bar's ⋮ starts with *Export chat* (a document icon); notes to self have the ⋮ now, with only this. While the whole chat loads, a dialog with the same icon: "Exporting the chat", "Loading the messages: 240 so far" and a thin progress bar, with *Cancel* (Back cancels too; a tap outside doesn't). Then Android's share sheet with the text file.

**Media cards (v0.27, D-206):** a message with a YouTube or Spotify link and no Stips card shows its card (as in 5.2, in the bubble's colors) above its words, under any reply quote; the link stays in the words. A long press on it opens the message's menu.

**Tip (v0.18, D-138):** on opening a chat where a reply can go, their newest message slides right a little with "Swipe right to reply" over it.

**A message's menu (v0.19, D-140):** a long press on a bubble (or its link card) gives the haptic tick and opens a small menu on it: *Reply* ↩ (only where the swipe can reply), *Copy*, *Forward* (Hebrew "העבר"; opens *Send to…*) and *Share* (Hebrew "שתף"; Android's share sheet). Forward and share leave out the opening reply carets; copy takes the message as written. TalkBack offers the same four as actions.

**Send to… (v0.19, D-139):** a full screen, for text shared from another app or a forwarded message:

```
┌──────────────────────────────────────┐
│ ✕  Send to…                          │  "Up to 5 chats", then "2 of 5 picked"
│    Up to 5 chats                     │
│ ╭ Message ─────────────────────────╮ │  the text as it will go, 5 lines at most
│ │ look at this question…           │ │
│ ╰──────────────────────────────────╯ │
│ [ 🔍 Search chats and people     ]   │  as on Chats: Chats, then People
│ ◉ Notes to self                 [ ]  │  always first
│ ◉ Yael · thanks!                [✓]  │  recent chats, more as the list nears its end
│ ◉ Dan · see you                 [ ]  │  with 5 picked, the rest dim; a tap says why
├──────────────────────────────────────┤
│ (◉ Yael ✕) (◉ Notes ✕)        (➤)   │  chips (a tap lets one go) and a 56 dp send
└──────────────────────────────────────┘
```

Picked rows are tinted secondaryContainer. Below 5 flowers (not a moderator) the site's line shows under the search and send is off. Signed out, the card to sign in. Sent to one chat, that chat opens (the screen makes way for it); to more, the screen closes with "Sent to 3 chats", or "Couldn't send to Dan" for the ones that failed. When none went, the picks stay with "Couldn't send. Try again."

**v0.25:** a shared feed's link is a card in the bubble (D-183): a 44 dp tile with its emoji (or the feed icon), the name in titleSmall semibold, "3 tags · New" and the tags on one line. A tap opens the feed's screen (5.11). A Vocaroo link is a 232 dp voice-note row in the bubble's colors, without ⋮ (the bubble's long press has *Copy*); a message that's only the link is just the row (D-184).

### 5.5 Profile (everyone's, social-style)

```
┌──────────────────────────────────────┐
│ ←  Itay (appears on scroll)   ⤴  ⚙   │  ⚙ only on your own profile
│ ◯ photo 📷     120      3,816  1,387 │  stats: questions · answers ·
│ (88 dp)     Questions Answers Flowers│  flowers (tap → that graph)
│ Itay                                 │  headlineSmall bold
│ Online now                           │  only for others
│ (🏅 Senior answerer) (🎂 17) (📅 On Stips for 6 years, 9 months) │
│ Bio text…                            │
│ ( 💬 Message )   or   ( ✎ Edit bio ) │
│ ┌──────────────────────────────────┐ │
│ │   ◜‾‾‾‾◝    Credibility          │ │  semicircle gauge, the site's
│ │  (  93  )   Perfect              │ │  four bands tuned to the theme,
│ │             +1 every 3–7 days    │ │  fills in reading direction;
│ │             What it means…       │ │  Stips' rating (v0.13); tap → sheet
│ └──────────────────────────────────┘ │
│ Your lists: Pinned · My questions · My answers (· Saved)   │ own profile only
│ [  Activity  |  Thanks wall  ]       │  sticky tabs
│ [Answers|Questions|Flowers]          │  segmented
│ 142  In the last 6 months            │  tap a bar: that week's count
│ ▁▃▅▂▇▁▁▃▅▆▂▁▃▅▂▇▁▁▃▅▆▂▁▃▅▂           │  26 weekly bars, oldest → newest
│ Flowers: answers that got a flower (question title, answer, time) │
│ Thanks wall: speech bubbles from their writers; 🗑 on your own    │
└──────────────────────────────────────┘
```

- Tapping any name or avatar (answers, thanks wall, chats, notifications) opens that user's profile. On the profile, tapping the photo opens it full screen.
- Tabs: **Thanks wall** (first and default; others can write on it) · **Activity**. A message's links are primary and underlined and open as everywhere, and a Vocaroo link has its voice note right below it (v0.26, D-190), a YouTube or Spotify link its card (v0.27, D-207).
- On your own profile: the camera button picks a new photo (system photo picker; straightened, cropped square, uploaded; since v0.23, D-159, a full-screen step first: the photo on black under a 62 % dark scrim with a clear circle and a thin white ring, "Drag and pinch to choose what shows in the circle", dragged and pinched (a double tap starts over), *Cancel* and *Save*; then a ring spins around the avatar until Stips has it, or "Stips didn't save the photo. Try again in a moment."; since v0.27 Stips keeps it, D-199), *Edit bio* opens a dialog (1000 characters since v0.18, D-129, with a hint about the quote line). With a photo, the camera button opens a small menu (v0.27): *Change photo* and *Remove photo*, which asks first ("Remove your profile photo?", *Remove*).
- **Bio (v0.18, D-129):** centered on a surfaceContainerLow card; a last line in `~tildes~` shows under it as "~ words ~", smaller and lighter, as on the site. Since v0.27 its links open (D-220), and the bio shows without Stips++'s block and the Stips+ mark (D-211); the editor too, its counter out of what's left beside them. For the developer, a text button *X-ray* (`</>`) under it opens a box (surfaceContainerHighest, 12 dp corners, left to right, monospace bodySmall): "N chars, M invisible", what each block says in primary, then the bio with each invisible character as "‹200B›", selectable.
- Signed out, the Profile tab is a `secondaryContainer` card — "Sign in to answer, chat and see your questions" + *Sign in*; then Saved and Settings.
- **Special accounts (v0.9, D-64):** Stips' gradient background as a 64 dp rounded band behind the top of the photo; the name in Stips' purple when it highlights it, with a blue ✓; an *Organization* (or *Stips' own account*) pill and `custom_rank` pills first among the badges; no age pill or numbers when Stips hides them. In expert mode, "user #id" under the name and *Server details* in the top bar.
- **Stips+ badge (v0.16, D-116):** when the bio has the *I use Stips+* line (its words or its link), a pill with ✨ and "Stips+" in white on the bio button's gradient (Stips green into blue and purple) comes right after any special badge. Since v0.27 the invisible mark counts too (D-211).
- **The creator's badge (v0.18, D-132):** "Stips+ creator" in Stips+'s gradient, on a 15 % tint of it, on his profile only since v0.19 (D-142); never by his name on questions, answers or chat cards.
- **Credibility sheet (v0.13, D-86):** tapping the gauge opens a tall sheet: the number in the band's color with "Credibility · Perfect" and its rate; status lines with icons (editing open from 50 or not; blocked days or for good); a card *When will the points reach…* with the target, a slider over the points ahead (it starts at the next milestone) and the day ("Around 3 Mar 2027, in 12 days", or "Between … and …" from 90 up) plus "If no points are taken away"; *Milestones* (30 back to activity, 50 editing, each rating, 100) with their dates; Stips' table with the current rating highlighted; on one's own profile, *Goals*: the senior answerer bar (500 flowers) and the moderator requirements with ✓, ✕ or ? (age, 100 points, 3,000 flowers, a year and a half, a year since the last block); then where it all comes from.
- **Block screen (v0.13, D-84):** over the whole app, a 🚫 in an error-container circle, the title ("You're blocked from activity for now", "This account is blocked for good" or "Stips has blocked this account"), Stips' reason in a card, "Ends: …" or "About N more days" with the date, the points, the rule in one line, "You can still read…", then *Continue reading* (filled), *Contact Stips* (outlined), *Stips' rules* and *Sign out* (text). Back also continues.

### 5.6 Sign in

```
┌──────────────────────────────────────┐
│ ←  Sign in to Stips                  │
│ [ Email                          ]   │
│ [ Password                     👁 ]   │
│ ( Sign in )                          │  progress inside the button
│ Your password goes only to Stips.    │  bodySmall
│ Stips+ keeps only the sign-in token. │
│ Create an account on Stips ↗         │
│ Forgot your password? ↗              │
└──────────────────────────────────────┘
```

**v0.25 (D-178):** the line under the button reads "Your password goes only to Stips, once, over an encrypted connection (HTTPS), and is never saved. The app keeps only the sign-in token Stips gives back, encrypted on this phone." The disclaimer under the links adds "It comes as is, without any warranty: use it at your own risk."

**Welcome (v0.9, D-61):** on the first launch after installing, the same form covers the app under "Stips+" (display, primary), "Welcome" and a line about the app, with *Continue as a guest* (outlined) under *Sign in*. Either one closes it for good; updates, links and shortcuts skip it.

**Intro, the language first (v0.21, D-150):** before *Welcome*, **Choose a language**: "Stips+" (display, primary), "Choose a language" (headline), "בחירת שפה" under it (the other language's words, titleMedium, onSurfaceVariant), "You can change it any time in Settings → Appearance.", then three large rows (16 dp corners, a radio button, titleMedium): *Phone's language (English)*, *עברית*, *English*, the picked one on secondaryContainer, the others on surfaceContainerHigh. A tap applies it at once: the screen comes back in that language and direction, still on this step. *Next* (filled, full width); no *Skip* and no ←. In Hebrew the words swap places.

**Intro (v0.14, D-98):** replaces the welcome screen. A top row: ← (from the second step), dots for the steps (the current one long), *Skip* on the choice steps. Steps: **Welcome** ("Stips+" display, "Welcome", a line, the look's picture; *Skip* · *Let's go*) → **Pick your look** (the look's picture, Theme System/Light/Dark, Dynamic color, accent swatches) → **Your Home** (the three layouts as pictures, Live new questions) → **Replies, made clear** (two answers replying, Easy reply · Show what answers reply to · Hide the carets, for answers and chats together) → **Sign in to Stips** (the sign-in form, *Continue as a guest*) → **Get notified on your phone?** (signed in: a notification's picture; *Not now* · *Turn on*) → **You're all set** (a check; *Start using Stips+*). Choices apply at once; the pages slide with the reading direction.

**v0.16 (D-114):** a **Swipes** step after *Replies*: "Swipe for quick actions", the picture of a question slid each way with *Swipe right* and *Swipe left* lines (each opens the list of choices), then the picture of two answers slid left (someone's, and one under your nickname) with the two answer lines, and "Swipe an answer to the right to reply to it". In *Replies*, the carets in the words are bold in the accent color.

### 5.7 Settings

**v0.27:** *Questions and answers* starts, under its picture, with **Likes and dislikes apart** (a switch, D-213); the picture's two answers show their votes, one score or the two numbers, cross-fading as it flips. *Privacy and safety* adds **Stips+**: *Show I use Stips+* (⊕, a switch, on; D-211). **New since the update (D-217):** a small badge dot (Material's, error color) on the Profile tab, on the gear of your profile (and the signed-out profile's *Settings* row), on *Questions and answers*' row, and before the new option's switch; opening its page clears them, the option's for the next visit. The intro adds a **Votes** step after *Replies*: "Votes", a line, one answer's votes as the switch sets them, and the switch.

**v0.25:** *Privacy and safety* adds three groups (D-175, D-176, D-180). **Privacy screen**: *Hide in recent apps* and *Block screenshots*, as switches; before Android 13 the first says it blocks screenshots too. **Chats lock**: *Lock chats*, a switch that asks for the fingerprint, face or screen lock to turn it on or off, or says "Set a screen lock on your phone first" without one. With it on, *Lock again* opens a dialog of radio rows: *As soon as you leave the app*, *After 1 minute away* (the default), *After 5…* and *After 30…*. **Security**: *How Stips+ protects your account* ↗ (SECURITY.md). *About* adds **Thanks** before *More*: Fallen, "Security and privacy advice"; a tap opens his profile (D-179).

**v0.24:** *Feeds* loses *Live updates in feeds* (D-169).

**v0.23:** the main page adds **Feeds** (under *Home*; the number of feeds): *Show my feeds on Home*, *Live updates in feeds* (one tag every Live interval, in turn; gone in v0.24), then **Your feeds** as rows (emoji, name, "3 tags · New"; a tap edits it), each with ↑ ↓ and ⋮ (*Share*, *Delete*), and *Create a feed*; then the ready-made feeds with *Add*. *Home* renames *Like the website* to *Hot, then topics (like the website)* ("חמות, ואז נושאים (כמו באתר)"); every layout's summary says the other list is a tap away. *Account* → *Profile photo and bio* opens your profile again (D-163). *About* adds **Test builds** (a switch, off: "Also offer builds that are still being tested…"; switching it checks again), **Last announcement** (opens it, or "No announcements yet"), and, under *For the creator* and only for Stips+'s creator, **Downloads** ("137 in all · 17 of the newest release (build 37)", with a note on what GitHub counts) (D-156–D-158). The updates row names a test build "0.23.39 (test build)".
**v0.21:** *Appearance* → *Interface* starts with **Language** (D-150): segmented buttons *System* · *עברית* · *English*, under "System follows the phone's language (English)."; picking one turns the app at once. *Questions and answers* → *Swipe left on your answer* loses *Delete answer* (D-152).

**v0.20:** *About* → *Update to 0.20.34* opens the APK in the browser (D-145); the row has no *Install* or download progress any more.

**v0.19:** the credit reads "Made with love by Eyal Shimshi ❤️" ("…אייל שימשי ❤️"), here and on the intro's last page; beside the profile button, a tonal *Buy me a coffee* ☕ that opens the browser (D-143).

**v0.18:** *Questions and answers* loses *Moderator badges* (always on, D-130). *About* adds **Updates** (D-134): a row that checks, offers *Update to 0.18.32* or *Install 0.18.32*, or says "You have the newest version · checked 5 min ago"; and *Check once a day*. *More* adds *Show the tips again* (D-138). The main page ends with "Made with love by Eyal Shimshi" and a tonal *Eyal on Stips* button (D-132); so does the intro's last page. The swipe lists add *Reply in private* (questions; others' answers).

**v0.16:** *Questions and answers* loses *Order of answers* (it's in the question now) and gains, under **Swiping an answer**, a picture of two answers slid left over their actions: someone's, and one under your own nickname ("You" when signed out). Live's controls (Home, and the Pen pals sheet) add "Home and Pen pals check at the same rate." Messages at the bottom of every screen swipe away down or sideways (D-111).

**v0.15 (#18):** *Appearance* ends with **Animations**: radio rows *Full animations*, *Less animations*, *No animations*, *Customized*; with *Customized*, switches follow for *Moving between screens*, *Opening search* (since v0.26, D-189), *Jumping to an answer or a message*, *Scrolling to the top*, *Glow*, *Moving elements* and *Quick*. *Home* adds **Swiping a question**: a picture of a row slid each way over its action, and *Swipe right* / *Swipe left* rows that open a list to pick from. *Questions and answers* adds **Swiping an answer**: *Swipe left on someone's answer* and *on your answer*. *Notifications* adds **Kinds of notifications** (three rows opening Android's settings for each channel) and **The notifications list** (*Show questions' titles and photos*).

**v0.14 (D-97):** an account card (photo, nickname; signed out, *Sign in to Stips*), then three groups, each row with what's chosen now: **Make it yours** — *Appearance* (the look's picture, then Colors and Interface), *Home* (the layouts as pictures, Hot questions, Live new questions, More for Home: channel chips, open the app on), *Questions and answers* (two answers replying, as the switches set them; Answers and replies; Order of answers; Times), *DM settings* (two chat bubbles, then the chat switches; the same in the chats screens' sheet). **On your phone** — *Notifications* (a notification's picture, phone notifications, how often, their status), *Widgets*. **More** — *Privacy and safety*, *Stips* (contact, rules, about), *About* (version, source, license, report a problem, disclaimer; *Show the intro again*; For experts: *Expert mode*, and with it *Diagnostics*; since v0.27 that group only on the developer's account, D-208). *Delete account* is on the account page.

**v0.9 (D-66):** a main page of rows with icons, each opening a page: **Account** (signed in: Profile photo and bio → your profile · Safe mode · Account details ↗ · Change password ↗ · Sign out; signed out, the row is *Sign in to Stips*) · **Home and reading** (Home's layout, radio rows · Hot questions on Home 3/5/10 · Which hot questions · Channel chips · Open the app on · Order of answers · Answers and replies, v0.10: Easy reply · Show what answers reply to · Moderator badges on answers · Count the seconds) · **Appearance** (Dynamic color · Accent swatches · Theme · Pure black · Show images · Animations) · **Notifications and widgets** (Phone notifications · Live controls · "Hot right now" widget · Chats widget) · **Privacy and safety** (Anonymous mode · Hidden content) · **Stips** (Contact ↗ · Rules ↗ · About Stips ↗ · Delete account ↗) · **About** (version, source, license, report a problem, disclaimer). Then **For experts**: *Expert mode*, and with it on, **Diagnostics** (network log, recent load times). ↗ rows open the Stips site in the browser.

Before v0.9, groups on one page (DESIGN-PHILOSOPHY §8): **Stips account** (signed in: Profile photo and bio → your profile · Safe mode · Account details ↗ · Change password ↗ · Sign out) · **Updates** (Phone notifications · Live new questions, each with its data cost) · **Colors** (Dynamic color · Accent swatches · Theme System/Light/Dark · Pure black) · **Interface** (Show images · Animations) · **Performance** (recent timings) · **Stips** (Contact ↗ · Rules ↗ · About Stips ↗ · Delete account ↗) · **About** (version, license, source, report a problem, disclaimer).

### 5.9 Ask a question

```
┌──────────────────────────────────────┐
│ ✕  Ask a question                    │
│ (In the Studies channel ✕)           │  only when asked from a channel
│ [ Your question              14/120 ]│  10–120 characters
│ [ More details (optional)   0/2000 ] │
│ (👤 Ask anonymously) (🔗 Add link)    │  anonymous → nickname field
│ ▬▬▬▬▬▬▬▬▬▬░░░░░░░░░░                 │  step 1 of 3
│ Step 1 of 3          ( Back ) (Next) │
└──────────────────────────────────────┘
```

- Step 2: chosen tags (removable, 1–5), "Add a tag" with Stips' completions, suggested tags as filter chips.
- Step 3: a photo grid from Stips' gallery for the first tag (search to change); tap to select (check mark); *Post*.
- A YouTube link skips the photo step. Over the daily cap: a card says how many questions a day are allowed.
- After posting, the new question opens in place of this screen. Anonymous mode forces *Ask anonymously*.

### 5.10 Pen pals (tab)

- Top bar "Pen pals"; a short intro line; cards with avatar (online dot), name, time and the message; ⋮ → Report / Hide / Hide everything from this user, or Delete on your own post.
- **v0.16 (D-115):** the top bar ends with the Live chip, as on Home: a tap turns it on or off, a long press opens *Live pen pals* (the switch, the shared rate, "Each check reads the board's newest 30 posts"). New posts slide in on top; at the top, the list scrolls to show them. Entering the tab, or coming back to the app on it, brings new posts in the same way.
- Tap a card → the private chat with its author (sign in first if needed).
- **Links (v0.24, D-173):** links in a post are primary and underlined, as in chats; a tap opens a picture link (imgbb) in the viewer, a Stips link in the app, others in the browser. The text isn't selectable, so a tap anywhere else on the card still opens the chat.
- **Voice notes (v0.25, D-184):** Vocaroo links are rows right below their links in the post's text, as in questions (v0.26, D-192); YouTube and Spotify links have their cards there (v0.27, D-207).
- *New post* opens a sheet: 255 characters, "My last message", *Send*; or explains what's missing (sign in, 5 flowers, the posting interval).
- Signed-in users outside ages 13–21 see Stips' "for teens" message instead of the board.

### 5.11 Feeds (tab, v0.23, D-166)

```
┌──────────────────────────────────────┐
│ Feeds                          +  ⚙  │  + new feed · ⚙ Settings → Feeds
│ 🎮 Gaming │ 📚 Studies │ 🎵 Music …  │  scrollable tabs; swipe between
│ ( New | Hot | Mixed )            ⋮   │  order; ⋮ Edit · Share · Delete
│ #games · #xbox · #ps5 · #fortnite …  │  the tags, two lines; tap to edit
│ ▢  Which console should I buy?…      │  the usual rows (swipes, Live)
│    3 answers · 2 pins · 5 min · Tal  │
└──────────────────────────────────────┘
```

- **Tabs:** one per feed (emoji and name), in Settings' order; swiping or tapping a tab moves between them, and only the feed that settles on screen asks Stips. Tapping the bottom bar's Feeds again goes to the top and reloads; entering the tab after a while reads the feed again. A feed just added (from a link, a tag or a ready-made one) opens.
- **The header:** segmented *New · Hot · Mixed* (the feed's order, kept); with *Hot*, chips *This week* · *This month*; the tags in up to two lines ("#a · #b · #c", tap → *Edit feed*); while tags load, "Reading the tags… 3 of 8" with a thin bar. ⋮ → *Edit feed*, *Share* (the link, through Android's sheet), *Delete* (confirms: "It's only on this phone…").
- **The list:** the usual question rows, swipes and all; more load near the end, a tag at a time as needed; "That's everything" at the end. Empty: "No questions with these tags yet" (or "No unanswered questions with these tags right now"). Live in feeds until v0.23.
- **Opening at once (v0.24, D-167):** a feed opens on what the phone kept, without a spinner; lists due are read behind it, and while the list's top is on screen what's new slides in on top (otherwise it waits for the top, or the next visit). With nothing kept, the skeleton and "Reading the tags… 3 of 8" for at most about a second, then what answered; slower tags come in later. A tag Stips couldn't read shows as a line under the tags, in the error color: "Stips couldn't read #גמירות right now. Stips+ will try again later." Switching *New* and *Mixed* shows at once; *Hot* the first time takes a moment.
- **No feeds yet:** a card with the DynamicFeed icon, "Your own feeds", a line on what a feed is (up to 15 tags, newest, hottest or mixed, kept on this phone), *Create a feed* (filled), and **Ready-made feeds**: five cards (emoji, name, their tags) with *Add* (then *Added*).
- **The editor** (a full-screen dialog, *New feed* / *Edit feed*, ✕ and *Save*): since v0.24 a 56 dp round button on secondaryContainer before *Name* shows the emoji (or an add-reaction icon), and opens the **emoji picker** (D-170): a sheet titled "Choose an emoji" with *No emoji* when there is one, a scrollable row of tabs with Material's emoji icons (🕒 recent, smileys, people, nature, food, travel, activities, objects, symbols, flags) that follow the scrolling and jump to their group, and a grid of 48 dp cells with 28 sp emoji under each group's name, the current one on secondaryContainer; until v0.23 a row of emoji chips. *Name* (30 characters), *Tags (3 of 15)* as input chips with ✕, a field "Add a tag" with + and Stips' suggestions as chips under it, *Order* as segmented *New · Hot · Mixed* with a line about the one picked (and the week or month chips for *Hot*), *Only unanswered questions* (a switch), *Leave out (0 of 15)* with its own field. *Save* needs a name and a tag.
- **Adding a tag from anywhere:** a long press on a question's #tag, or the tag page's ≡+ button, opens a sheet *Add #tag to a feed*: your feeds, each with a checkbox ticked when it has the tag (a tap adds or takes it out; a feed keeps at least one; "Full: 15 tags" when it can't take more), and *New feed with #tag* (the editor, with the tag in it).
- **A shared feed (v0.25, D-183):** a feed's link (`www.shimshii.com/stips-plus/feed/…`), from anywhere in Stips+ or another app, opens the feed's own screen. It has ←, the feed's emoji and name, and ⤴ to share the link; then "8 tags · Only unanswered" in primary, its tags, and "Leaves out …". *Add to my feeds* comes next (filled, full width), or *In your feeds: open it* (outlined, with ✓) when one of yours has the same tags. The order's segmented buttons can be tried (with the week or month chips), and the feed's questions follow, as in the tab. Added, the Feeds tab opens on it; with the most feeds already, a message says so. In a chat, the link is a card (5.4). Until v0.24 it was a dialog, *Add the feed "name"?*. Without the app, the site's page shows the feed and links to the app.

### 5.12 Search (v0.26, D-186 to D-189)

```
┌──────────────────────────────────────┐
│ ← ( כאב בטן                       ✕ )│  the search, editable
│  Questions │  Topics  │  People      │  opens on the tab Settings picks
│ (⇅ Relevance ▾) (📅 Any time ▾)      │  Google's order and dates (Questions)
│ About 15,300 results                 │  Google's count (Hebrew only)
│ ╭──╮ Stomach ache after eating       │  rows: a 56 dp squircle photo (or
│ ╰──╯ 6 May 2026 … the words around…  │  a letter), the title, the words
│               …                      │  right under it, no lines between
│ (‹ Previous)   Page 1 of 10   (Next ›)│  the app's pager
│          Google's branding           │
└──────────────────────────────────────┘
```

- **Opening it** (D-187, D-189). Home's pill is a button. Tapped, it becomes the screen's field while the screen opens down from it over Home, in 200 ms; Back folds it up into the pill (the back gesture too). This plays with *Full* and *Less* animations (Settings → Animations → *Opening search*); with it off, the screen comes as other screens do. The keyboard comes up. The screen shows the recent searches (ten, *Clear*; a long press on one asks *Delete from recent searches?*) or a line on what's found. As you type: "Search questions for "…"", the topic "#…", topics Stips suggests as chips, and people (five at most). The keyboard's Search key shows *Questions \| Topics \| People* for what was searched, on the tab Settings → Home → Search → *Results open on* picks (*Questions* by default); "Search questions for "…"" opens Questions, and "#word" opens the topic. Topics: the topic as typed and those Stips suggests; People: by nickname.
- **Questions** (D-186, D-188): Stips' own search engine (Google's) on a page of the app's own, in its background, text and accent colors, light or dark, Hebrew right to left or English. Each result is the app's question row: a 56 dp squircle with the photo, or the title's first letter on secondary container when there's none or pictures are off; the title (16 sp, medium), and Google's words right under it (14 sp, 2 dp apart), the question's date first in the text color and the searched words bold. No lines between rows; a pressed row darkens. The whole row is the tap target, and the question opens in the app; Back finds the results scrolled where they were. Over them, two chips like the answers' sort chip (filled when not the usual): the order (*Relevance*, *Newest first*, *Oldest first*) and the dates (*Any time*, *Today and yesterday*, *Past week*, *Past month*, *Past year*, *Custom range…*: a calendar to pick days up to today; the chip then shows them, "6.5 – 12.5"). Google does both; each new search starts by relevance, any time. Under the results: *Previous* (tonal), "Page 2 of 10", *Next* (filled), hidden with one page; then Google's branding, centered (on a white pill in dark mode). Google's count (in Hebrew only) and "Did you mean" stay, and any ads it shows. "Search on Google" is hidden.
- **Editing the search** shows the rows instead of the results; Back brings the results back. While loading, a thin bar on top (gone after 12 s, though results still come). If the page fails (Google's script doesn't load, or doesn't start within 20 s), an error card with *Retry*, and a new search loads the page again too; without Android System WebView, a card that says so.

### 5.8 Notifications

```
┌──────────────────────────────────────┐
│ ←  Notifications                     │
│ ┌ Get notified on your phone       ┐ │  only while phone notifications
│ │ …every few minutes while you use │ │  are off; *Turn on* asks Android's
│ │ your phone…                      │ │  permission (13+), then whether
│ └ ( Turn on )                      ┘ │  Stips+ may run in the background
│ (💬) Dana answered your question… • │  unread: bold, tinted row, dot
│      5 min                           │
│ (🌸) Your answer got a flower        │  icon by type: answer, flower,
│      2 h                             │  thanks, badge, message, other
└──────────────────────────────────────┘
```

- **v0.15 (#13, D-104):** under the phone card, filter chips *All · Updates · Flowers and thanks · System messages* (a badge counts the new ones in each; tapping the chip that's on turns it off). In *All*, a rounded secondaryContainer line: "New since your last visit: 12 new answers on 3 questions · 2 flowers · a thanks message". Then **From Stips' team**: the team's unopened notices from the last 30 days as tinted cards (errorContainer for a removal, tertiaryContainer otherwise) until opened. Then sections **Today · Yesterday · This week · Earlier**. A long press on a row opens a small menu: *Mark as read* (new or pinned ones), *Stop updates* (on an update; the message offers *Undo*). With a category chosen, older pages load one at a time with *Load older notifications* (a rare kind may never fill the screen); in *All* they load as you scroll.
- Rows are uniform (icon, two lines of text, time; a note or removed points on one extra line). New items (Stips' `viewed` flag, or newer than what the app last showed) are bold, lightly tinted and dotted. Times: the time for today and yesterday (the section says the day), else the date. With *Show questions' titles and photos* on (Settings → Notifications), a row about a question adds its title (when the sentence doesn't already say it) and a 44 dp photo.
- **Stips' team (v0.13, D-82):** a removal (⚖ on error container), a report's outcome (⚑) or a note (🛡) starts with who it's from ("Removed by Stips' team", "About your report", "From Stips' team"), takes up to three lines, shows the team's words in a rounded surfaceContainerHigh box (as the site's "system-msg"), and "N credibility points removed" in error. A tap opens a dialog: the text, *The team's words*, the points, "Your credibility now: 61, Reliable. Rises by a point a day.", and for a removal how to appeal, with *Contact Stips*, *Open* (the question or profile) and *Close*.
- Tapping opens the question or profile. Pull to refresh; older pages load at the end.
- **One row per question (v0.17, D-124):** a question's updates share one row, where the newest of them is: its words, then "3 updates · 7 new answers" (primary while any is new), the time and dot, and a ⌄ button that shows each update under it (indented, two lines, its time and dot; a tap opens at that one). A tap on the row opens at the first of its new answers and marks them all read; the long press offers *Mark as read* and *Stop updates*. The chips' badges count rows.
- **One sentence per question (v0.18, D-128), in place of the above's line and ⌄:** the row reads as one of Stips' sentences, the newest about answers with the total ("התקבלו 6 תשובות חדשות לשאלה: …"). No summary line above the list. A flower's icon is Stips' tulip in its colors (coral petals, a deeper middle one, a green stem) on a light coral circle, here and wherever flowers show. Older pages load as the list nears its end, also with a chip chosen (after 4 pages with nothing in that chip, *Load older notifications* again). A team notice's phone notification opens its dialog.
- **The badge (v0.17, D-122):** the bell's number is the rows the bell will show as new, from Stips+'s own record (Stips' count only fills in until the first page has been read). While the app is on screen the page is read when Stips' count goes up and every minute on Home.
- Opening the list clears the bell's badge (Stips marks them seen, as on the site), and takes the phone's notifications about answers, flowers and thanks out of the shade (v0.11).
- Phone notifications (v0.11, D-73; channels per kind since v0.15): channels that pop up, *Updates*, *Flowers and thanks*, *System messages* and *Messages*. Up to 5 new items per check, each opening its item in the app; updates on one question share one notification that a newer burst replaces, with "3 updates · 7 new answers" (v0.17, D-123); one notification per chat with unread messages (who wrote, the last message, a count), opening the chat. Opening a chat clears its notification. Since v0.27 (D-203) a chat's is a conversation with the sender's round photo, and has *Reply* (typed in the shade) and *Mark as read*; a reply that couldn't go leaves "Your message wasn't sent. It's waiting in the chat: tap to open it." A question's (D-218) has *Stop updates* (a bell crossed out) and *Mark as read*, a flower's or a thanks message's *Mark as read*; *Stop updates* leaves "No more updates about this question." for 4 seconds, silently, or, when it couldn't, how to stop them in the question.

### 5.9 Phone notifications in Settings (v0.11, D-74)

```
┌──────────────────────────────────────┐
│ Phone notifications            [on]  │
│ How often to check                   │
│ (1 min)(2 min)(5 min)(15 min)        │  while the phone is awake
│ Last check at 14:32: nothing new.    │
│ ⚠ Battery saving holds the checks    │  only while Android saves battery
│   back … ( Allow )                   │  on Stips+; likewise "off in
│ ( Check now )  Send a test           │  Android" and "restricted"
└──────────────────────────────────────┘
```

- The status line: no check yet; nothing new; how many were sent; or that the last check couldn't reach Stips (with the error code). Times are clock times.
- Warnings, each with its fix: notifications off in Android (→ the app's notification settings), restricted background use (→ app info), battery saving (→ Android's own "let it run in the background?" question), and, when none of those applies, no check for an hour (→ app info). They're read again whenever the screen comes back.
- *Check now* runs a check at once and says what it found; *Send a test* posts a sample. Expert mode adds a line with Android's standby group, the last run and the interval.
- **The offer** (once, signed in, after the welcome): "Get notified on your phone?" (*Turn on* / *Not now*), or, when they're already on but Android saves battery on Stips+, "Let notifications arrive on time" (*Allow* / *Not now*).

## 6. System surfaces

| Surface | Since v0.2 |
|---|---|
| Share sheet | Question and profile links, and a message's *Share* (v0.19). Also a target: shared text goes to chats through *Send to…* (v0.19, D-139; from v0.18 a shared Stips link opened instead, D-135). An exported chat goes as a text file (v0.27, D-205) |
| Browser | "Open on Stips", sign-up, password reset, the account pages in Settings |
| Other apps | YouTube and Spotify links open in their apps when the phone has them (v0.27, D-206) |
| Link handling | `stips.co.il/ask/…`, `/profile/…`, `/messages` (user-enabled) |
| Notifications | Opt-in phone notifications in two channels that pop up (*Answers and activity*, *Messages*), checked every few minutes while the phone is awake and about every 15 minutes otherwise (v0.11). Messages can be answered and marked read from the shade (v0.27, D-203) |
| Photo picker | Choosing a profile photo (no storage permission) |
| Home-screen widget | "Hot right now" (v0.6, D-51): hot questions, ⟳, taps open the app |
| Chats widget | v0.9, D-67: latest chats with name, last message, clock time and an unread badge (bold when unread); the title counts unread; a tap opens the chat; signed out, a line asks to sign in |
| Launcher shortcuts | *Hot* and *Chats* (v0.8, D-57): touch and hold the icon; Material glyphs in deep Stips green on the light circle of the shortcut icon guidelines |
| Browser (updates) | v0.20, D-145: *Update* opens the new APK's link; the browser downloads it and opening the file goes to Android's installer, which confirms. In v0.18–v0.19 Stips+ downloaded it and opened the installer itself, with the permission to install apps (gone in v0.20) |

## 7. Localization

- English (`values/`) and Hebrew (`values-iw/`). The app follows the phone's language.
- Hebrew copy is gender-neutral: plural or infinitive forms ("לכתוב תשובה", "אפשר לנסות שוב").
- User content sets its own direction (Hebrew questions read RTL even in the English UI); Latin names and numbers inside Hebrew text are isolated.
- Relative times are formatted in the user's language from the server's absolute time (Asia/Jerusalem).

## 8. Accessibility

- Question rows read as one sentence: "Is my pendant nice?, 3 answers, 5 minutes ago, by Mendy".
- Every icon button has a label; vote buttons announce the score, and since v0.21 whether they're yours (checked toggles).
- Text scales to 200%: titles wrap to 3 lines, rows grow.
- Reduced motion: the in-app *Animations* switch and the system animation scale turn transitions into fades.

## 9. Content and tone

- Sentence case, verbs on buttons, no exclamation marks.
- Errors say what happened and what to do: "Can't reach Stips right now. Check your connection and try again."
- Disclaimer (About, sign-in screen footer): "An independent app, not affiliated with Stips."
