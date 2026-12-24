package com.gprayer.app.core

/**
 * «المواقيت بتوقيت المدينة مش توقيت الجهاز»: the zone a place keeps, so a phone set to another
 * zone (travel, a wrong system clock) still shows the city's own prayer times.
 *
 * A country's main zone covers almost every place in the bundled table; where a country spans
 * several zones the biggest city's zone is used, and a place with no country falls back to the
 * zone its longitude sits in.
 */
object TimeZones {

    private val BY_COUNTRY = mapOf(
        "EG" to "Africa/Cairo", "SA" to "Asia/Riyadh", "AE" to "Asia/Dubai", "QA" to "Asia/Qatar",
        "KW" to "Asia/Kuwait", "BH" to "Asia/Bahrain", "OM" to "Asia/Muscat", "YE" to "Asia/Aden",
        "JO" to "Asia/Amman", "PS" to "Asia/Hebron", "LB" to "Asia/Beirut", "SY" to "Asia/Damascus",
        "IQ" to "Asia/Baghdad", "SD" to "Africa/Khartoum", "LY" to "Africa/Tripoli",
        "TN" to "Africa/Tunis", "DZ" to "Africa/Algiers", "MA" to "Africa/Casablanca",
        "MR" to "Africa/Nouakchott", "SO" to "Africa/Mogadishu", "DJ" to "Africa/Djibouti",
        "KM" to "Indian/Comoro", "TR" to "Europe/Istanbul", "IR" to "Asia/Tehran",
        "PK" to "Asia/Karachi", "IN" to "Asia/Kolkata", "BD" to "Asia/Dhaka", "AF" to "Asia/Kabul",
        "ID" to "Asia/Jakarta", "MY" to "Asia/Kuala_Lumpur", "SG" to "Asia/Singapore",
        "BN" to "Asia/Brunei", "TH" to "Asia/Bangkok", "VN" to "Asia/Ho_Chi_Minh",
        "PH" to "Asia/Manila", "CN" to "Asia/Shanghai", "HK" to "Asia/Hong_Kong",
        "TW" to "Asia/Taipei", "JP" to "Asia/Tokyo", "KR" to "Asia/Seoul", "KP" to "Asia/Pyongyang",
        "MN" to "Asia/Ulaanbaatar", "KZ" to "Asia/Almaty", "UZ" to "Asia/Tashkent",
        "TM" to "Asia/Ashgabat", "TJ" to "Asia/Dushanbe", "KG" to "Asia/Bishkek",
        "AZ" to "Asia/Baku", "AM" to "Asia/Yerevan", "GE" to "Asia/Tbilisi", "RU" to "Europe/Moscow",
        "UA" to "Europe/Kyiv", "BY" to "Europe/Minsk", "MD" to "Europe/Chisinau",
        "RO" to "Europe/Bucharest", "BG" to "Europe/Sofia", "GR" to "Europe/Athens",
        "AL" to "Europe/Tirane", "MK" to "Europe/Skopje", "RS" to "Europe/Belgrade",
        "BA" to "Europe/Sarajevo", "HR" to "Europe/Zagreb", "SI" to "Europe/Ljubljana",
        "ME" to "Europe/Podgorica", "XK" to "Europe/Belgrade", "HU" to "Europe/Budapest",
        "SK" to "Europe/Bratislava", "CZ" to "Europe/Prague", "PL" to "Europe/Warsaw",
        "AT" to "Europe/Vienna", "CH" to "Europe/Zurich", "DE" to "Europe/Berlin",
        "IT" to "Europe/Rome", "FR" to "Europe/Paris", "ES" to "Europe/Madrid",
        "PT" to "Europe/Lisbon", "NL" to "Europe/Amsterdam", "BE" to "Europe/Brussels",
        "LU" to "Europe/Luxembourg", "GB" to "Europe/London", "IE" to "Europe/Dublin",
        "DK" to "Europe/Copenhagen", "NO" to "Europe/Oslo", "SE" to "Europe/Stockholm",
        "FI" to "Europe/Helsinki", "IS" to "Atlantic/Reykjavik", "EE" to "Europe/Tallinn",
        "LV" to "Europe/Riga", "LT" to "Europe/Vilnius", "MT" to "Europe/Malta",
        "CY" to "Asia/Nicosia", "US" to "America/New_York", "CA" to "America/Toronto",
        "MX" to "America/Mexico_City", "BR" to "America/Sao_Paulo", "AR" to "America/Argentina/Buenos_Aires",
        "CL" to "America/Santiago", "CO" to "America/Bogota", "PE" to "America/Lima",
        "VE" to "America/Caracas", "EC" to "America/Guayaquil", "BO" to "America/La_Paz",
        "PY" to "America/Asuncion", "UY" to "America/Montevideo", "GY" to "America/Guyana",
        "SR" to "America/Paramaribo", "NG" to "Africa/Lagos", "GH" to "Africa/Accra",
        "SN" to "Africa/Dakar", "ML" to "Africa/Bamako", "NE" to "Africa/Niamey",
        "TD" to "Africa/Ndjamena", "CM" to "Africa/Douala", "CI" to "Africa/Abidjan",
        "BF" to "Africa/Ouagadougou", "GN" to "Africa/Conakry", "SL" to "Africa/Freetown",
        "LR" to "Africa/Monrovia", "TG" to "Africa/Lome", "BJ" to "Africa/Porto-Novo",
        "GM" to "Africa/Banjul", "GW" to "Africa/Bissau", "ET" to "Africa/Addis_Ababa",
        "KE" to "Africa/Nairobi", "TZ" to "Africa/Dar_es_Salaam", "UG" to "Africa/Kampala",
        "RW" to "Africa/Kigali", "BI" to "Africa/Bujumbura", "ZA" to "Africa/Johannesburg",
        "ZW" to "Africa/Harare", "ZM" to "Africa/Lusaka", "MW" to "Africa/Blantyre",
        "MZ" to "Africa/Maputo", "AO" to "Africa/Luanda", "CD" to "Africa/Kinshasa",
        "CG" to "Africa/Brazzaville", "GA" to "Africa/Libreville", "CF" to "Africa/Bangui",
        "MG" to "Indian/Antananarivo", "MU" to "Indian/Mauritius", "SC" to "Indian/Mahe",
        "AU" to "Australia/Sydney", "NZ" to "Pacific/Auckland", "FJ" to "Pacific/Fiji"
    )

    /** The zone of a country code, or the zone the longitude sits in when the country is unknown. */
    fun forCountry(code: String, lon: Double = 0.0): String {
        val key = code.trim().uppercase()
        BY_COUNTRY[key]?.let { return it }
        // Fifteen degrees of longitude to the hour; the sign is inverted in the Etc/GMT names.
        val hours = Math.round(lon / 15.0).toInt().coerceIn(-12, 14)
        return if (hours == 0) "Etc/GMT" else "Etc/GMT" + (if (hours > 0) "+" else "-") + Math.abs(hours)
    }

    fun zone(code: String, lon: Double = 0.0): java.time.ZoneId =
        runCatching { java.time.ZoneId.of(forCountry(code, lon)) }
            .getOrDefault(java.time.ZoneId.systemDefault())
}
