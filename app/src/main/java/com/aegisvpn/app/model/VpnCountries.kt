package com.aegisvpn.app.model

enum class VpnRegion(val label: String) {
    ALL("All"),
    ASIA("Asia"),
    EUROPE("Europe"),
    AMERICAS("Americas"),
    OCEANIA("Oceania"),
    MIDDLE_EAST_AFRICA("MEA")
}

data class VpnCountry(
    val code: String,
    val name: String,
    val city: String,
    val flag: String,
    val region: VpnRegion,
    val keywords: List<String> = emptyList()
)

object VpnCountries {
    const val AUTO_CODE = "AUTO"

    val AUTO = VpnCountry(
        code = AUTO_CODE,
        name = "Fastest / Auto",
        city = "Best available location",
        flag = "🌐",
        region = VpnRegion.ALL
    )

    val ALL: List<VpnCountry> = listOf(
        VpnCountry("IN", "India", "Mumbai / Bengaluru", "🇮🇳", VpnRegion.ASIA, listOf("india", "mumbai", "bom", "blr", "delhi", "del", "chennai", "maa", "hyderabad", "hyd")),
        VpnCountry("SG", "Singapore", "Singapore", "🇸🇬", VpnRegion.ASIA, listOf("singapore", "sin", "sgp")),
        VpnCountry("JP", "Japan", "Tokyo / Osaka", "🇯🇵", VpnRegion.ASIA, listOf("japan", "tokyo", "nrt", "hnd", "osaka", "kix")),
        VpnCountry("KR", "South Korea", "Seoul", "🇰🇷", VpnRegion.ASIA, listOf("korea", "seoul", "icn")),
        VpnCountry("HK", "Hong Kong", "Hong Kong", "🇭🇰", VpnRegion.ASIA, listOf("hong kong", "hongkong", "hkg")),
        VpnCountry("TW", "Taiwan", "Taipei", "🇹🇼", VpnRegion.ASIA, listOf("taiwan", "taipei", "tpe")),
        VpnCountry("MY", "Malaysia", "Kuala Lumpur", "🇲🇾", VpnRegion.ASIA, listOf("malaysia", "kuala", "kul")),
        VpnCountry("US", "United States", "New York / Los Angeles", "🇺🇸", VpnRegion.AMERICAS, listOf("usa", "united states", "nyc", "lax", "sfo", "chi", "mia", "dal", "sea", "atl", "ashburn", "us-")),
        VpnCountry("CA", "Canada", "Toronto / Vancouver", "🇨🇦", VpnRegion.AMERICAS, listOf("canada", "toronto", "yyz", "vancouver", "yvr", "montreal", "yul")),
        VpnCountry("BR", "Brazil", "São Paulo", "🇧🇷", VpnRegion.AMERICAS, listOf("brazil", "sao paulo", "gru")),
        VpnCountry("MX", "Mexico", "Mexico City", "🇲🇽", VpnRegion.AMERICAS, listOf("mexico", "mex")),
        VpnCountry("GB", "United Kingdom", "London / Manchester", "🇬🇧", VpnRegion.EUROPE, listOf("uk", "united kingdom", "britain", "london", "lon", "lhr", "manchester")),
        VpnCountry("DE", "Germany", "Frankfurt / Berlin", "🇩🇪", VpnRegion.EUROPE, listOf("germany", "frankfurt", "fra", "berlin", "ber", "munich", "muc")),
        VpnCountry("NL", "Netherlands", "Amsterdam", "🇳🇱", VpnRegion.EUROPE, listOf("netherlands", "holland", "amsterdam", "ams")),
        VpnCountry("FR", "France", "Paris", "🇫🇷", VpnRegion.EUROPE, listOf("france", "paris", "cdg", "par")),
        VpnCountry("CH", "Switzerland", "Zurich / Geneva", "🇨🇭", VpnRegion.EUROPE, listOf("switzerland", "swiss", "zurich", "zrh", "geneva", "gva")),
        VpnCountry("SE", "Sweden", "Stockholm", "🇸🇪", VpnRegion.EUROPE, listOf("sweden", "stockholm", "arn")),
        VpnCountry("NO", "Norway", "Oslo", "🇳🇴", VpnRegion.EUROPE, listOf("norway", "oslo", "osl")),
        VpnCountry("FI", "Finland", "Helsinki", "🇫🇮", VpnRegion.EUROPE, listOf("finland", "helsinki", "hel")),
        VpnCountry("IE", "Ireland", "Dublin", "🇮🇪", VpnRegion.EUROPE, listOf("ireland", "dublin", "dub")),
        VpnCountry("IT", "Italy", "Milan / Rome", "🇮🇹", VpnRegion.EUROPE, listOf("italy", "milan", "mil", "rome", "fco")),
        VpnCountry("ES", "Spain", "Madrid / Barcelona", "🇪🇸", VpnRegion.EUROPE, listOf("spain", "madrid", "mad", "barcelona", "bcn")),
        VpnCountry("PL", "Poland", "Warsaw", "🇵🇱", VpnRegion.EUROPE, listOf("poland", "warsaw", "waw")),
        VpnCountry("AU", "Australia", "Sydney / Melbourne", "🇦🇺", VpnRegion.OCEANIA, listOf("australia", "sydney", "syd", "melbourne", "mel")),
        VpnCountry("NZ", "New Zealand", "Auckland", "🇳🇿", VpnRegion.OCEANIA, listOf("new zealand", "auckland", "akl")),
        VpnCountry("AE", "United Arab Emirates", "Dubai", "🇦🇪", VpnRegion.MIDDLE_EAST_AFRICA, listOf("uae", "dubai", "dxb", "abu dhabi")),
        VpnCountry("TR", "Turkey", "Istanbul", "🇹🇷", VpnRegion.MIDDLE_EAST_AFRICA, listOf("turkey", "turkiye", "istanbul", "ist")),
        VpnCountry("ZA", "South Africa", "Johannesburg", "🇿🇦", VpnRegion.MIDDLE_EAST_AFRICA, listOf("south africa", "johannesburg", "jnb"))
    )

    private val byCode: Map<String, VpnCountry> = ALL.associateBy { it.code }

    fun fromCode(code: String?): VpnCountry {
        if (code.isNullOrBlank() || code.equals(AUTO_CODE, ignoreCase = true)) return AUTO
        return byCode[code.uppercase()] ?: AUTO
    }

    fun findOrNull(code: String?): VpnCountry? {
        if (code.isNullOrBlank()) return null
        return byCode[code.uppercase()]
    }

    private val AMBIGUOUS_LOWERCASE_CODES = setOf("my", "it", "no", "in", "us", "at", "id", "be", "to", "me", "is")

    /**
     * Attempts to infer a country code from a WireGuard profile's name or endpoint hostname.
     */
    fun detectCountryCode(profileName: String, endpoint: String = ""): String? {
        val raw = "$profileName $endpoint"
        val lower = raw.lowercase()
        val rawTokens = Regex("[^A-Za-z0-9]+").split(raw).filter { it.isNotBlank() }
        val lowerTokens = rawTokens.map { it.lowercase() }.toSet()

        // 1. Check explicit multi-char keywords using whole-token matching (prevents "private" -> "it", "deluxe" -> "del")
        for (country in ALL) {
            if (country.keywords.any { kw ->
                    val k = kw.trimEnd('-').lowercase()
                    k.length >= 3 && (lowerTokens.contains(k) || (k.contains(' ') && lower.contains(k)))
                }
            ) {
                return country.code
            }
        }

        // 2. Check delimited ISO-2 codes (e.g. "DE-FRA", "sg_node", "UK-fast").
        // Skip ambiguous lowercase English words ("my", "no", "it", etc.) unless uppercase or followed by digits/code.
        for ((index, token) in rawTokens.withIndex()) {
            val upper = token.uppercase()
            val candidateCode = if (upper == "UK") "GB" else upper
            if (!byCode.containsKey(candidateCode)) continue

            val isAllUpper = token == upper && token.length == 2
            val isAmbiguous = token.lowercase() in AMBIGUOUS_LOWERCASE_CODES
            val nextLooksLikeNodeId = rawTokens.getOrNull(index + 1)?.all { it.isDigit() } == true
            val isPrefixedRegion = index == 0 && rawTokens.size >= 2 && nextLooksLikeNodeId

            if (!isAmbiguous || isAllUpper || isPrefixedRegion) {
                return candidateCode
            }
        }
        return null
    }

    fun filter(
        query: String,
        region: VpnRegion,
        onlyWithServers: Boolean,
        serverCounts: Map<String, Int>
    ): List<VpnCountry> {
        val q = query.trim().lowercase()
        return ALL.filter { country ->
            val matchesRegion = region == VpnRegion.ALL || country.region == region
            val matchesServer = !onlyWithServers || (serverCounts[country.code] ?: 0) > 0
            val matchesQuery = q.isEmpty() ||
                country.name.lowercase().contains(q) ||
                country.city.lowercase().contains(q) ||
                country.code.lowercase().contains(q) ||
                country.keywords.any { it.contains(q) }
            matchesRegion && matchesServer && matchesQuery
        }
    }
}
