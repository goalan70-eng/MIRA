package com.aislebyte.mira.photos

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonPhotoSearchFilterTest {
    @Test
    fun includesBothEndsOfAnInclusiveDateRangeAndFallsBackToDateAdded() {
        val zone = ZoneId.of("America/New_York")
        val day = LocalDate.of(2026, 3, 8)
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val window = PersonPhotoSearchFilter(from = day, through = day).dateWindow(zone)

        assertFalse(window.includes(start - 1, start / 1000))
        assertTrue(window.includes(start, 0))
        assertTrue(window.includes(end - 1, 0))
        assertFalse(window.includes(end, 0))
        assertTrue(window.includes(0, start / 1000))
        assertFalse(window.includes(0, 0))
        assertTrue(PersonPhotoSearchFilter().dateWindow(zone).includes(0, 0))
    }

    @Test
    fun matchesAlbumByItsVolumeAndBucketEvenIfTheNameChanges() {
        val album = PersonPhotoAlbum("external_primary", "19", "Camera")
        val filter = PersonPhotoSearchFilter(album = album)

        assertTrue(filter.includesAlbum(album.copy(name = "Renamed")))
        assertFalse(filter.includesAlbum(album.copy(bucketId = "20")))
        assertFalse(filter.includesAlbum(album.copy(volume = "sd-card")))
        assertFalse(filter.includesAlbum(null))
        assertTrue(PersonPhotoSearchFilter().includesAlbum(null))
    }
}
