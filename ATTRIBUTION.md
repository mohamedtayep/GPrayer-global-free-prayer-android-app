# Attribution — العائد | Globe Prayer

Every library and asset in this app is free and openly licensed. Nothing here is
paid, unlicensed, or of unknown origin.

> Content is not code: the Quran translations and hadith texts carry their own terms, which
> are not the Unlicense — see `THIRD-PARTY-NOTICES.md`.

## Code libraries

| Component | Use | Version | Licence | Source |
|---|---|---|---|---|
| Adhan Java (`com.batoulapps.adhan:adhan`) | Prayer time and qibla calculation | 1.2.1 | MIT | https://github.com/batoulapps/adhan-java |
| AndroidX Core KTX (`androidx.core:core-ktx`) | Android compatibility helpers | 1.9.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| AndroidX AppCompat (`androidx.appcompat:appcompat`) | Activities, themes, back-compat widgets | 1.6.1 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| AndroidX ViewPager2 (`androidx.viewpager2:viewpager2`) | Swiping between mushaf pages | 1.0.0 | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| Kotlin standard library | Language runtime | 1.8.22 | Apache-2.0 | https://kotlinlang.org |
| desugar_jdk_libs (`com.android.tools:desugar_jdk_libs`) | java.time on older Android versions | 2.0.3 | GPL-2.0 with Classpath Exception | https://developer.android.com/studio/write/java8-support |

## Fonts

| File | Licence | Source |
|---|---|---|
| `res/font/tajawal_regular.ttf`, `tajawal_bold.ttf` — Tajawal by Boutros | SIL Open Font License 1.1 (`licenses/OFL-Tajawal.txt`) | https://github.com/google/fonts/tree/main/ofl/tajawal |
| `res/font/amiri_regular.ttf`, `amiri_bold.ttf` — Amiri by Khaled Hosny | SIL Open Font License 1.1 (`licenses/OFL-Amiri.txt`) | https://github.com/google/fonts/tree/main/ofl/amiri |
| `res/font/scheherazade_regular.ttf`, `scheherazade_bold.ttf` — Scheherazade New by SIL | SIL Open Font License 1.1 | https://github.com/google/fonts/tree/main/ofl/scheherazadenew |

## Audio

One adhan recording is bundled (the Madinah adhan). It was loudness-normalised to
about -10 LUFS integrated, true peak -1.0 dBFS, and encoded mono at 64 kbps. The
user can point the app at an audio file of their own instead.

| File | Recording | Licence | Source |
|---|---|---|---|
| `res/raw/adhan_1.mp3` (1:26, mono 64 kbps, 692 KB) | "The Adhan — Muslim Call to Prayer", muezzin Aaqib Azeez | **CC0 1.0** (public domain dedication) | https://commons.wikimedia.org/wiki/File:The_Adhan_-_Muslim_Call_to_Prayer_-_Aaqib_Azeez.mp3 |

No recording of a living reciter under an unclear or commercial licence is used.
The user can also point the app at an audio file of their own.

## Photographs

| File | Subject | Author | Licence | Source |
|---|---|---|---|---|
| `res/drawable-nodpi/aqsa_bg_day.webp`, `aqsa_bg_night.webp`, and the `_blur` copies | The southern façade and silver dome of Al-Aqsa Mosque, Jerusalem | Godot13 | **CC BY-SA 4.0** | https://commons.wikimedia.org/wiki/File:Jerusalem-2013-Al-Aqsa_Mosque_04.jpg |

The photograph was cropped, lightened for the day background and darkened for the night one, and a
quarter-size blurred copy of each was made for the frosted panes. Those modified images stay under
CC BY-SA 4.0; the licence covers the images only, not the app's code or the rest of the app.

Attribution line: "Godot13, CC BY-SA 4.0, via Wikimedia Commons."

## Text content

| Content | Source | Licence / terms |
|---|---|---|
| Quran text (`res/raw/quran_simple.txt`, 6,236 ayat, verbatim) | Tanzil Quran Text, simple edition v1.1 | CC BY 3.0 — https://tanzil.net |
| Sahih al-Bukhari, Sahih Muslim, Sunan Abu Dawud, Tirmidhi, an-Nasa'i, Ibn Majah — 34,153 hadith, **Arabic only** (`assets/content/hadith_*.xz`) | Arabic text from `fawazahmed0/hadith-api` (digitised from sunnah.com); Arabic book titles from `AhmedBaset/hadith-json` | **The Unlicense / public domain.** The dataset's LICENSE file dedicates it to the public domain "for any purpose, commercial or non-commercial" (https://github.com/fawazahmed0/hadith-api/blob/1/LICENSE). The Arabic matn of these collections is itself a classical public-domain work. **No English translation is bundled**, so no translator's or publisher's text is redistributed. Fetched at build time, stored compressed, no network at runtime. |
| Hisn al-Muslim — 132 chapters, 267 adhkar (`assets/content/adhkar.xz`) | hisnmuslim.com Arabic API (the book's own publisher) | Read at build time and bundled offline. Book: Sa'id ibn Ali ibn Wahf al-Qahtani. |
| City names for offline reverse geocoding (`assets/content/cities.xz`, 6,463 places) | GeoNames `cities15000` | CC BY 4.0 — https://www.geonames.org |

## Live radio

The radio tab streams public stations; nothing is stored or redistributed.

| Station | Stream | Source |
|---|---|---|
| إذاعة القرآن الكريم من القاهرة | `https://stream.radiojar.com/8s5u5tpdtwzuv` | RadioJar / Egyptian Radio |
| إذاعة القرآن الكريم من مكة | `https://stream.radiojar.com/0tpy1h0kxtzuv` | RadioJar / Saudi Radio |
| السنة النبوية | `https://radiosunna.radioca.st/stream` | Radio.co |
| الرقية الشرعية | `https://qurango.net/radio/roqiah` (fallbacks: `backup.qurango.net/radio/roqiah`, `https://radio.xecod.com/station/roqya`) | Qurango, OmniRadio |

## Other

| Component | Use | Licence |
|---|---|---|
| XZ for Java (`org.tukaani:xz:1.9`) | Decompresses the bundled hadith, adhkar and city tables | Public domain |

## Quran text

| File | Licence | Source |
|---|---|---|
| `res/raw/quran_simple.txt` (1,338,090 bytes, 6,266 ayahs, 114 surahs) | Tanzil Quran Text — Creative Commons Attribution (the metadata file states `license="cc-by"`) | https://tanzil.net/download/ — Tanzil Quran Text (Simple) |

The file is bundled **verbatim**: not edited, not reordered, no ayah added or removed.
Surah names, ayah counts and juz starts come from Tanzil's `quran-data.xml`
(`copyright="(C) 2008-2009 Tanzil.info" license="cc-by"`), compiled into `QuranMeta.kt`.
Tanzil asks that the text is distributed unmodified and attributed to tanzil.net; both hold here.

Why not the Quran Foundation (quran.com) Content API: their APIs require registering an
application and obtaining client credentials, which this build could not do. The Tanzil text is
the same Uthmani/Simple corpus that most open Quran apps are built on, and it carries a clear
licence. The Quran text and the English translation are bundled at build time; the app never
fetches scripture over the network. The **only** runtime network call in the whole app is the
update check (one `GET` for `version.json`, see `PRIVACY.md`).

## English translation

M. Pickthall, *The Meaning of the Glorious Koran* (1930) — public domain (the translator died in
1936, so the translation is out of copyright). Text retrieved at build time from the
quran.com API v4 (`/quran/translations/19`) and bundled as `assets/content/translation_en.xz`.
It is shown unmodified, under each ayah, only when the reader turns it on in Settings.

## Icons

Material Design icon paths (settings, place, calendar, explore, arrow back,
chevrons) — Apache-2.0, https://github.com/google/material-design-icons.
The launcher icon and the widget preview were drawn for this project.

## Mushaf page boundaries

The 604 page boundaries of the Madani mushaf (which surah and ayah each page starts at) come
from the **Tanzil Project** — https://tanzil.net — and are bundled as
`assets/content/mushaf_pages.json.gz` (2.7 KB). Tanzil's terms: verbatim copies of their Quran
text may be copied and distributed, the text may not be changed, and any application using it must
credit Tanzil and link to tanzil.net. The credit is shown in the app under "عن التطبيق" and at the
foot of the page view.

Tanzil publishes page boundaries only, not the fifteen line breaks of a printed page: the line
layout is computed by the app at display time, so a page is faithful to the Madani pagination but
is not a facsimile of the King Fahd Complex print.

## Mushaf page images

The 604 page images (`mushaf/pages/001..604.webp`, served from the project's GitHub Pages site
and downloaded by the app on demand) are the Madani mushaf pages of the **King Fahd Glorious
Qur'an Printing Complex** (KFGQPC), taken from
[SakinaDevGroup/mushaf-madani-cdn](https://github.com/SakinaDevGroup/mushaf-madani-cdn)
(`light/p<n>.png`, 1080x2160). They are re-encoded to 1240-pixel WebP for size only; the page
content is not altered. The repository publishes no separate licence text, so the images are
used as they are published: free distribution of the KFGQPC Madani mushaf for reading.

The **Uthmani text** bundled for search and copying (`assets/content/quran_uthmani.json.gz`) is
the Hafs text of the same KFGQPC edition.

