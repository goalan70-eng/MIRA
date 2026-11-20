package com.aislebyte.mira.photos

import java.time.LocalDate
import java.time.ZoneId

internal data class PersonPhotoAlbum(val volume: String, val bucketId: String, val name: String) {
    val key: Pair<String, String> get() = volume to bucketId
}

internal data class PersonPhotoSearchFilter(
    val from: LocalDate? = null,
    val through: LocalDate? = null,
    val album: PersonPhotoAlbum? = null,
) {
    val hasValidDates: Boolean get() = from == null || through == null || from <= through

    fun includesAlbum(candidate: PersonPhotoAlbum?): Boolean = album == null ||
        (candidate != null && album.volume == candidate.volume && album.bucketId == candidate.bucketId)

    fun dateWindow(zone: ZoneId): PersonPhotoDateWindow = PersonPhotoDateWindow(
        from?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
        through?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli(),
    )
}

internal data class PersonPhotoDateWindow(val start: Long?, val endExclusive: Long?) {
    fun includes(takenMillis: Long, addedSeconds: Long): Boolean {
        if (start == null && endExclusive == null) return true
        val date = takenMillis.takeIf { it > 0L }
            ?: addedSeconds.takeIf { it in 1..(Long.MAX_VALUE / 1_000) }?.times(1_000)
            ?: return false
        return (start == null || date >= start) && (endExclusive == null || date < endExclusive)
    }
}
