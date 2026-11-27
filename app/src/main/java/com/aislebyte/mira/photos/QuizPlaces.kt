package com.aislebyte.mira.photos

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val NEARBY_KM = 25.0

// Natural Earth 1:10m Populated Places v5.1.2, public domain. These are points, not municipal boundaries.
private val places: List<QuizPlace> by lazy {
    requireNotNull(QuizPlace::class.java.getResourceAsStream("/com/aislebyte/mira/photos/quiz-places.tsv"))
        .bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.map { row ->
                val (lat, lon, country, en, ko) = row.split('\t')
                QuizPlace(lat.toDouble(), lon.toDouble(), country, en, ko)
            }.toList()
        }
}

internal data class QuizPlace(val lat: Double, val lon: Double, val country: String, val english: String, val korean: String) {
    fun distanceKm(latitude: Double, longitude: Double): Double {
        val y = sin(Math.toRadians(latitude - lat) / 2)
        val x = sin(Math.toRadians(longitude - lon) / 2)
        val a = y * y + cos(Math.toRadians(lat)) * cos(Math.toRadians(latitude)) * x * x
        return 12742.0 * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }

    fun choices(ko: Boolean, random: Random): List<String> {
        fun name(place: QuizPlace) = if (ko) place.korean else place.english
        val answer = name(this)
        // Avoid neighboring suburbs that would also be reasonable answers.
        fun plausible(candidates: List<QuizPlace>) = candidates.shuffled(random).asSequence()
            .filter { abs(it.lat - lat) > 1 || it.distanceKm(lat, lon) > 2 * NEARBY_KM }
            .map(::name).filter { it != answer }
        val local = plausible(places.filter { it.country == country }).distinct().take(3).toList()
        if (local.size == 3) return listOf(answer) + local
        return listOf(answer) + (local.asSequence() + plausible(places)).distinct().take(3).toList()
    }
}

internal fun nearbyQuizPlace(photo: QuizPhoto): QuizPlace? {
    val lat = photo.latitude ?: return null
    val lon = photo.longitude ?: return null
    if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
    var nearest: QuizPlace? = null
    var limit = NEARBY_KM
    for (place in places) {
        if (abs(place.lat - lat) > NEARBY_KM / 110.0) continue
        val distance = place.distanceKm(lat, lon)
        if (distance <= limit) {
            limit = distance
            nearest = place
        }
    }
    return nearest
}
