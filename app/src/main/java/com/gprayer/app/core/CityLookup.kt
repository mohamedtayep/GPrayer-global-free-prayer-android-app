package com.gprayer.app.core

import android.content.Context
import java.util.Locale

/**
 * Offline reverse geocoding and search over the bundled place table (`cities.xz`).
 *
 * SPEC: the table is tab-separated and has five mandatory fields plus one optional:
 *   lat \t lon \t arabic \t latin \t countryCode \t [governorate]
 * Both the five-column and the six-column file must load; a missing governorate is "".
 * Everything here runs on the device: no network, no Play Services.
 */
object CityLookup {

    private class City(
        val lat: Double,
        val lon: Double,
        val ar: String,
        val en: String,
        val cc: String,
        val gov: String
    )

    private var cities: List<City>? = null

    /** Lower-cased search key per city, built once so a search never re-lowercases the table. */
    private var keys: List<String>? = null

    @Synchronized
    private fun load(context: Context): List<City> {
        cities?.let { return it }
        val out = ArrayList<City>(48_000)
        for (line in Assets.unxz(context, "cities.xz").lineSequence()) {
            if (line.startsWith("#") || line.isBlank()) continue
            val f = line.split('\t')
            if (f.size < 5) continue
            val lat = f[0].toDoubleOrNull() ?: continue
            val lon = f[1].toDoubleOrNull() ?: continue
            out.add(
                City(
                    lat = lat,
                    lon = lon,
                    // SPEC: a name shown on screen never carries the vowel marks GeoNames
                    // sometimes ships («أَلْمَنْصُورَة» reads as «المنصورة»).
                    ar = stripMarks(f[2].trim()),
                    en = f[3].trim(),
                    cc = f[4].trim().uppercase(Locale.ROOT),
                    // SPEC: the governorate column is optional — the five-column table still works.
                    gov = stripMarks(f.getOrNull(5)?.trim().orEmpty())
                )
            )
        }
        cities = out
        keys = null
        return out
    }

    @Synchronized
    private fun keys(context: Context): List<String> {
        keys?.let { return it }
        val list = load(context)
        val k = ArrayList<String>(list.size)
        for (c in list) k.add(normalize(c.ar) + "\u0000" + c.en.lowercase(Locale.ROOT) + "\u0000" + normalize(c.gov))
        keys = k
        return k
    }

    fun count(context: Context): Int = load(context).size

    /** Every country code present in the place table, sorted. */
    fun countries(context: Context): List<String> =
        load(context).map { it.cc }.filter { it.isNotBlank() }.distinct().sorted()

    /** One hit from the offline list: what to show, where it is, and which governorate. */
    data class Hit(
        val name: String,
        val latin: String,
        val lat: Double,
        val lon: Double,
        val country: String = "",
        val gov: String = "",
        val distanceKm: Double = -1.0
    ) {
        /** "المنصورة · الدقهلية" — the governorate disambiguates same-named villages. */
        val label: String get() = if (gov.isBlank()) name else "$name · $gov"
    }

    /** Free-text search over the table: Arabic or Latin name, governorate, or country. */
    fun search(context: Context, query: String, limit: Int = 25): List<Hit> {
        // SPEC: Arabic spelling must not decide whether a place is found — «المنصورة» and
        // «منصورة» are the same town, and the table writes it once.
        val q = normalize(query)
        if (q.length < 2) return emptyList()
        val list = load(context)
        val k = keys(context)
        val out = ArrayList<Hit>(limit)
        for (i in list.indices) {
            if (k[i].contains(q)) {
                val c = list[i]
                out.add(Hit(c.ar.ifBlank { c.en }, c.en, c.lat, c.lon, c.cc, c.gov))
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** Every place in one country, so a country query always has something to pick from. */
    fun citiesInCountry(context: Context, country: String, limit: Int = 40): List<Hit> {
        val cc = country.trim().uppercase(Locale.ROOT)
        if (cc.length != 2) return emptyList()
        val out = ArrayList<Hit>()
        for (c in load(context)) {
            if (c.cc == cc) {
                out.add(Hit(c.ar.ifBlank { c.en }, c.en, c.lat, c.lon, c.cc, c.gov))
                if (out.size >= limit) break
            }
        }
        return out
    }

    /**
     * SPEC: a country with no pick yet gets a default — the place nearest the country's own
     * centroid, so the screen is never empty and the user is never left standing.
     */
    fun countryDefault(context: Context, country: String): Hit? {
        val cc = country.trim().uppercase(Locale.ROOT)
        val list = load(context).filter { it.cc == cc }
        if (list.isEmpty()) return null
        val lat = list.sumOf { it.lat } / list.size
        val lon = list.sumOf { it.lon } / list.size
        // SPEC: a country's default must be a place a reader recognises, not whichever hamlet
        // happens to sit on the centroid. Governorate names repeat on their provincial capital
        // («القاهرة · القاهرة»), so those are preferred when the table carries them.
        val provinces = list.mapNotNull { it.gov.takeIf { g -> g.isNotBlank() } }.toSet()
        val candidates = if (provinces.isEmpty()) list else list.filter { it.gov in provinces && it.ar in provinces }
        val pool = candidates.ifEmpty { list }
        val best = pool.minByOrNull { haversineSq(it.lat, it.lon, lat, lon) } ?: return null
        return Hit(best.ar.ifBlank { best.en }, best.en, best.lat, best.lon, best.cc, best.gov,
            Math.sqrt(haversineSq(best.lat, best.lon, lat, lon)) * 6371.0)
    }

    /** The governorate of a place already chosen by name, so the home screen can show «جرجا · سوهاج». */
    /**
     * The city name the interface should show: the Latin name in an English interface, the Arabic
     * one in an Arabic interface. A place with no Latin name keeps its Arabic name rather than
     * being shown as an empty label.
     */
    fun displayName(context: Context, name: String): String {
        if (name.isBlank()) return name
        if (LocaleHelper.tag() != "en") return name
        val key = normalize(name)
        for (c in load(context)) {
            if (normalize(c.ar) == key) return c.en.ifBlank { c.ar }
        }
        return name
    }

    fun governorateOf(context: Context, name: String): String {
        if (name.isBlank()) return ""
        val key = normalize(name)
        for (c in load(context)) {
            if (normalize(c.ar) == key || c.en.equals(name, true)) return c.gov
        }
        return ""
    }

    /** The country of the nearest city to a point, which is how the method follows the place. */
    fun countryAt(context: Context, lat: Double, lon: Double): String? =
        nearestHit(context, lat, lon)?.country?.takeIf { it.isNotBlank() }

    /**
     * SPEC: there is no "no results" state — any point on earth resolves to its nearest place,
     * however far that is. [Hit.distanceKm] lets the screen say how far when it matters.
     */
    fun nearestHit(context: Context, lat: Double, lon: Double, onlyCountry: String? = null): Hit? {
        val list = load(context)
        if (list.isEmpty()) return null
        var best: City? = null
        var bestD = Double.MAX_VALUE
        for (c in list) {
            if (onlyCountry != null && c.cc != onlyCountry) continue
            val d = haversineSq(c.lat, c.lon, lat, lon)
            if (d < bestD) {
                bestD = d
                best = c
            }
        }
        val city = best ?: return null
        return Hit(
            name = city.ar.ifBlank { city.en },
            latin = city.en,
            lat = city.lat,
            lon = city.lon,
            country = city.cc,
            gov = city.gov,
            distanceKm = Math.sqrt(bestD) * 6371.0
        )
    }

    /** The nearest place's display name, or null only when the table itself is empty. */
    fun nearest(context: Context, lat: Double, lon: Double): String? {
        val hit = nearestHit(context, lat, lon) ?: return null
        val arabic = Locale.getDefault().language == "ar"
        return if (arabic) hit.name else hit.latin.ifBlank { hit.name }
    }

    /**
     * Folds the differences that Arabic place names vary by: the definite article, hamza forms,
     * alef maqsura, ta marbuta, tatweel and diacritics. Applied to both sides of a search.
     */
    /** Removes Arabic vowel marks, tatweel and the superscript alef; keeps the letters. */
    fun stripMarks(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            if (ch == '\u0640' || ch in '\u064B'..'\u0652' ||
                ch == '\u0670' || ch == '\u0653' || ch == '\u0654' || ch == '\u0655'
            ) {
                continue
            }
            sb.append(ch)
        }
        return sb.toString().trim()
    }

    private fun normalize(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw.lowercase(Locale.ROOT)) {
            when (ch) {
                '\u0623', '\u0625', '\u0622' -> sb.append('\u0627')
                '\u0649' -> sb.append('\u064A')
                '\u0629' -> sb.append('\u0647')
                '\u0640' -> {}
                in '\u064B'..'\u0652' -> {}
                else -> sb.append(ch)
            }
        }
        return sb.toString().split(' ')
            .joinToString(" ") { token ->
                if (token.length > 2 && token.startsWith("\u0627\u0644")) token.substring(2) else token
            }
            .trim()
    }

    /** Squared great-circle distance in radians — comparing squares avoids 44k sqrt calls. */
    private fun haversineSq(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat1 - lat2)
        val dLon = Math.toRadians(lon1 - lon2)
        val mLat = Math.toRadians((lat1 + lat2) / 2.0)
        val x = dLon * Math.cos(mLat)
        return dLat * dLat + x * x
    }
}
