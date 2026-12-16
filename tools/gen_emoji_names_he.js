// Makes app/src/main/assets/emoji_names_he.txt (v0.27): the Hebrew emoji names other Stips apps write between colons
// (":לב_אדום:"), so Stips+ can show each as its emoji again. From the Unicode CLDR Hebrew emoji names (the "tts" names
// of common/annotations/he.xml and common/annotationsDerived/he.xml), written as those apps write them (nameOf).
// Only emoji go in (those in Unicode's emoji-test.txt), each in its fully-qualified form so Android draws it in color.
//   curl -o he.xml https://raw.githubusercontent.com/unicode-org/cldr/release-49/common/annotations/he.xml
//   curl -o he-derived.xml https://raw.githubusercontent.com/unicode-org/cldr/release-49/common/annotationsDerived/he.xml
//   curl -o emoji-test.txt https://unicode.org/Public/emoji/latest/emoji-test.txt
//   node tools/gen_emoji_names_he.js he.xml he-derived.xml emoji-test.txt app/src/main/assets/emoji_names_he.txt
const fs = require("fs");
const [annotations, derived, emojiTest, outFile] = process.argv.slice(2);

const VS16 = 0xfe0f;
const ZWJ = 0x200d;

/** The key of an emoji: its code points in hex, "-" between them and "_" for the joiner, without FE0F. */
function keyOf(text) {
  let key = "";
  let joined = false;
  for (const ch of text) {
    const cp = ch.codePointAt(0);
    if (cp === VS16) continue;
    if (cp === ZWJ) { joined = true; continue; }
    if (key) key += joined ? "_" : "-";
    key += cp.toString(16).padStart(4, "0");
    joined = false;
  }
  return key;
}

// Every emoji Unicode lists, by key, in its fully-qualified form (or the best one it has).
const RANK = { "fully-qualified": 0, component: 1, "minimally-qualified": 2, unqualified: 3 };
const forms = new Map();
let emojiVersion = "";
for (const line of fs.readFileSync(emojiTest, "utf8").split(/\r?\n/)) {
  if (line.startsWith("# Version:")) emojiVersion = line.split(":")[1].trim();
  const m = line.match(/^([0-9A-F ]+);\s*([a-z-]+)\s*#/);
  if (!m) continue;
  const text = String.fromCodePoint(...m[1].trim().split(/\s+/).map((h) => parseInt(h, 16)));
  const rank = RANK[m[2]] ?? 9;
  const key = keyOf(text);
  const known = forms.get(key);
  if (!known || rank < known.rank) forms.set(key, { text, rank });
}

const decode = (s) => s.replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&");

/**
 * A name as the other apps write it: no nikud, Latin letters in lower case, "_" for each run of spaces and punctuation,
 * none at the ends. Hebrew's geresh and gershayim (׳ ״) are part of words ("ג׳ירף"), so they stay, and straight quotes
 * are written as them.
 */
function nameOf(tts) {
  return tts
    .normalize("NFC")
    .replace(/[\u0591-\u05BD\u05BF\u05C1\u05C2\u05C4\u05C5\u05C7]/g, "")
    .replace(/['\u2018\u2019]/g, "\u05F3")
    .replace(/["\u201C\u201D]/g, "\u05F4")
    // The keycaps "#" and "*" are named in words: "מקש_סולמית", "מקש_כוכבית".
    .replace(/^(מקש: )#$/, "$1סולמית")
    .replace(/^(מקש: )\*$/, "$1כוכבית")
    .toLowerCase()
    .replace(/[^\p{L}\p{N}\u05F3\u05F4]+/gu, "_")
    .replace(/^_+|_+$/g, "");
}

const names = new Map(); // key -> name
let cldrVersion = "";
for (const file of [annotations, derived]) {
  const xml = fs.readFileSync(file, "utf8");
  const v = xml.match(/cldrVersion="([^"]+)"/) || xml.match(/<version number="\$Revision: ([^ $]+)/);
  if (v && !cldrVersion) cldrVersion = v[1];
  for (const m of xml.matchAll(/<annotation cp="([^"]+)" type="tts">([^<]+)<\/annotation>/g)) {
    const key = keyOf(decode(m[1]));
    if (!forms.has(key) || names.has(key)) continue;
    const name = nameOf(decode(m[2]));
    if (name) names.set(key, name);
  }
}

// One emoji per name: when two share a name, the first (the plainer one, from he.xml) keeps it.
const byName = new Map();
for (const [key, name] of names) if (!byName.has(name)) byName.set(name, key);

const hexOf = (text) => [...text].map((ch) => ch.codePointAt(0).toString(16)).join("-");
let text =
  `# Hebrew emoji names (v0.27), as other Stips apps write them between colons: Unicode CLDR ${cldrVersion || "49"}'s\n` +
  `# Hebrew "tts" names (annotations and annotationsDerived he.xml), nikud left out, Latin letters in lower case, quotes\n` +
  `# as ׳ and ״, "#" and "*" in words, "_" for spaces and punctuation; only emoji in Unicode's emoji-test.txt\n` +
  `# (Emoji ${emojiVersion}), in their fully-qualified form.\n` +
  `# Copyright (c) Unicode, Inc. Unicode data files: https://www.unicode.org/terms_of_use.html (Unicode License v3).\n` +
  `# One per line: the name, a space, then the code points in hex joined by '-'. Regenerate: MAINTAINING.md, "Emoji".\n`;
for (const [name, key] of byName) text += name + " " + hexOf(forms.get(key).text) + "\n";
fs.writeFileSync(outFile, text, "utf8");
console.log("names", byName.size, "bytes", Buffer.byteLength(text, "utf8"));
