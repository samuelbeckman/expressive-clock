package app.expressiveclock.core

import java.io.Reader
import java.text.Normalizer
import java.time.ZoneId
import java.time.zone.ZoneRulesException
import java.util.Locale

private val combiningMarks = Regex("\\p{M}+")

internal fun normalizeCitySearch(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(combiningMarks, "").lowercase(Locale.ROOT).trim()

internal data class CatalogueCity(val location: WorldCity, val countryCode: String, val names: Set<String>) {
    private val normalizedNames = "\n" + normalizeCitySearch(names.joinToString("\n")) + "\n"
    val normalizedCity = normalizeCitySearch(location.city)
    private val searchLocation = normalizeCitySearch("${location.region}\n$countryCode\n${location.zone.id}")

    fun matches(tokens: List<String>): Boolean = tokens.all { it in normalizedNames || it in searchLocation }
    fun matchesName(query: String): Boolean = "\n$query\n" in normalizedNames
}

/** Population-ordered GeoNames records, limited to time zones supported by the runtime. */
internal fun readCityCatalogue(reader: Reader, resolveZone: (String) -> ZoneId = ZoneId::of): List<CatalogueCity> =
    reader.buffered().lineSequence().filter { it.isNotBlank() }.mapNotNull { line ->
        val f = line.split('\t')
        require(f.size == 9) { "Invalid city catalogue record" }
        val latitude = f[5].toDouble()
        val longitude = f[6].toDouble()
        require(latitude in -90.0..90.0 && longitude in -180.0..180.0)
        val zone = try {
            resolveZone(f[4])
        } catch (_: ZoneRulesException) {
            return@mapNotNull null
        }
        val city = WorldCity(zone, f[1], f[2], "geonames:${f[0]}", latitude, longitude)
        CatalogueCity(city, f[3], (f[8].split('|') + city.city).filter { it.isNotBlank() }.toSet())
    }.toList()

private val suggestedCityIds = listOf("2643743", "1850147", "5128581", "2988507", "1880252", "2147714", "5368361", "292223")
    .map { "geonames:$it" }

internal fun searchCityCatalogue(all: List<CatalogueCity>, existing: List<WorldCity>, query: String): List<WorldCity> {
    val q = normalizeCitySearch(query)
    val tokens = q.split(Regex("\\s+")).filter { it.isNotEmpty() }
    val matches = all.asSequence().filter { entry -> entry.matches(tokens) }
        .filterNot { entry -> existing.any { it.sameLocation(entry.location) } }
    if (q.isEmpty()) {
        val popular = suggestedCityIds.asSequence()
            .mapNotNull { id -> all.firstOrNull { it.location.id == id } }
            .filterNot { entry -> existing.any { it.sameLocation(entry.location) } }
        val remaining = matches.filterNot { it.location.id in suggestedCityIds }
        return (popular + remaining).take(6).map { it.location }.toList()
    }
    // Exact names take precedence over aliases containing the query and country-wide matches.
    return matches.sortedBy { entry ->
        when {
            entry.matchesName(q) -> 0
            entry.normalizedCity.startsWith(q) -> 1
            else -> 2
        }
    }.take(if (q.isEmpty()) 6 else 200).map { it.location }.toList()
}
