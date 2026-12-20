# Third-party notices — content

The app's code is covered by `LICENSE`. This file covers everything the app ships or
downloads that is not code.

## Content: the code licence does not cover it

The code is Unlicense. The content is not covered by it. Every Quran translation, hadith
text or other pack, whether it ships inside the APK or is downloaded later, carries its own
terms, and those terms travel with the pack. The catalogue draws on two translation
publishers, and they do not ask for the same things.

## Quran text

<!-- PENDING: replace this whole section with the sentence the builder confirms. Do not ship
     the block below as it stands. -->

The text in `assets/content/quran_uthmani.json` is **not yet identified**. The builder confirms
which edition it is with a byte check, and the sentence follows that answer:

- **If it is byte-identical to `quran-ws/quran-tajweed` `editions/uthmani-hafs.json`:**
  *"Quran text: the Uthmani Hafs edition distributed with quran-ws/quran-tajweed v0.5.0; that
  project records no upstream source for it, and it is the base the tajweed offsets are measured
  against."*
- **If it is the King Fahd Complex edition (KFGQPC `UthmanicHafs-v-3.0`):**
  *"Quran text: King Fahd Glorious Qur'an Printing Complex, Uthmanic Hafs v3.0, used under the
  Complex's published usage rights, reproduced in `assets/licenses/quran-tajweed-LICENSE.txt`."*

One rule either way: the King Fahd line must never be used for the text the tajweed offsets were
measured on. `editions/uthmani-hafs.json` is explicitly not that text — of its 6,236 ayahs, 345
are byte-identical to the KFGQPC Hafs and the rest are not.

## Quran translations — Tanzil Project

The Quran translations come from the Tanzil Project and are used under its Terms of Use,
which say, verbatim:

> The translations provided at this page are for non-commercial purposes only. If used
> otherwise, you need to obtain necessary permission from the translator or the publisher.
>
> If you are using more than three of the following translations in a website or
> application, we require you to put a link back to this page to make sure that subsequent
> users have access to the latest updates.

Source page: https://tanzil.net/trans/

GPrayer is free, carries no ads and sells nothing, so the non-commercial condition holds.
Because the app ships more than three translations, it links back to the page above: in the
app under Settings → About, and in this file.

The seven editions are declared, one per interface, in `app/src/main/assets/content/content_packs.json`
together with their size and SHA-256:

| Locale | Edition | Translator |
|---|---|---|
| en | `eng-abdullahyusufal` | Abdullah Yusuf Ali |
| fr | `fra-muhammadhamidul` | Muhammad Hamidullah |
| es | `spa-muhammadisagarc` | Muhammad Isa Garcia |
| tr | `tur-diyanetisleri` | Diyanet Isleri |
| ru | `rus-elmirkuliev` | Elmir Kuliev |
| in | `ind-indonesianislam` | Indonesian Islamic Affairs Ministry |
| ur | `urd-muhammadjunagar` | Muhammad Junagarhi |

**If GPrayer ever becomes commercial** — a price, ads, in-app purchases, or paid support —
these seven editions must be removed or permission obtained from the translator or the
publisher. The Arabic Quran text the app bundles is a classical work and is not affected.

## Tajweed annotations — Quran.ws

Tajweed annotations: Quran.ws (quran-ws/quran-tajweed), corpus 0.5.0, licensed CC BY 4.0,
modified — converted to the app's binary span format.

The offsets are measured against that project's `editions/uthmani-hafs.json`, the edition whose
upstream source the project does not record. They are not offsets into the King Fahd Complex
text and must not be described as such.

Quran.ws licenses its code under MIT and its data under CC BY 4.0, and waives the attribution
requirement for use inside a product. This line is given anyway, because an APK that carries the
spans also carries the data, and attribution is required when the data is available to others as
data.

Licence texts, as published at tag v0.5.0:

- `assets/licenses/quran-tajweed-LICENSE.txt` — the project's LICENSE (11,240 bytes)
- `assets/licenses/quran-tajweed-CC-BY-4.0.txt` — the full CC BY 4.0 text (17,023 bytes)
- `assets/licenses/quran-tajweed-annotations-LICENSE.txt` — `@quran.ws/tajweed-annotations` (1,078 bytes)
- `assets/licenses/quran-tajweed-rules-LICENSE.txt` — `@quran.ws/tajweed-rules` (1,072 bytes)
- `assets/licenses/quran-tajweed-schemes-LICENSE.txt` — `@quran.ws/tajweed-schemes` (1,072 bytes)

Total 31,485 bytes.

## Quran translations — QuranEnc

The QuranEnc editions in the catalogue are used under QuranEnc's terms, summarised in the
catalogue as: republication is permitted with the source and the version named, **the text may
not be modified**, and the publisher must be given an update path and a way to report an error.

Source page: https://quranenc.com/en/#terms

Three obligations follow, and the app meets all three:

- **Attribution with source and version** — the credit line in the reader names the translator
  and the publisher, and the catalogue records the version each edition was taken at.
- **No modification** — the text is converted from QuranEnc's format into this app's container
  and is otherwise untouched. No edition is edited, corrected or shortened.
- **An update path and a reporting channel** — Settings offers "report an error" on a
  translation, and the catalogue can be refreshed without a new APK.

The QuranEnc entries carry their own `licence` block in `translations_index.json`, so a reader
can always see which publisher's terms apply to the page in front of them.

## Hadith

The six Arabic hadith books ship inside the APK and are read offline. No licence statement
accompanies their digital source, and none is claimed here beyond the fact that the Arabic
text is a classical work long out of copyright. Hadith translations and hadith grades are
not shipped.

## Fonts

- `res/font/kfgqpc_hafs.ttf` — KFGQPC Hafs V3.0, © 2010 King Fahd Glorious Quran Printing Complex,
  AlMadinah AlMunawarrah. Used free of cost under the KFGQPC EULA; the font is unmodified
  (no subsetting, no format conversion, no metric changes). 301,356 bytes,
  sha256 `c9dd7e71a454565b13d89e5e6f2663a918acb0a20a23eea31eccb32a3aeec47a`, taken from
  `qurancomplex.gov.sa/files/fonts/hafs-3.0.zip`. The EULA grants use, copying and distribution
  free of cost and forbids selling the font or modifying it. The font stays the Complex's
  property. If GPrayer is ever sold, this font needs a fresh agreement with the Complex.
- `res/font/amiri_quran.ttf` — Amiri Quran, © Khaled Hosny and the Amiri project, SIL Open Font
  License 1.1. The licence ships at `assets/licenses/OFL-AmiriQuran.txt`. 136,920 bytes.
