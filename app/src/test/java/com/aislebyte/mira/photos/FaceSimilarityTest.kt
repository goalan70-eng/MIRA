package com.aislebyte.mira.photos

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FaceSimilarityTest {
    @Test fun comparesDirectionIndependentlyOfEmbeddingMagnitude() {
        assertEquals(1.0, cosineFaceSimilarity(floatArrayOf(3f, 4f), floatArrayOf(6f, 8f))!!, 1e-12)
        assertEquals(0.0, cosineFaceSimilarity(floatArrayOf(1f, 0f), floatArrayOf(0f, 1f))!!, 1e-12)
        assertEquals(-1.0, cosineFaceSimilarity(floatArrayOf(3f, 4f), floatArrayOf(-6f, -8f))!!, 1e-12)
    }

    @Test fun invalidEmbeddingsAreNotCandidates() {
        assertNull(cosineFaceSimilarity(floatArrayOf(), floatArrayOf()))
        assertNull(cosineFaceSimilarity(floatArrayOf(1f, 1f), floatArrayOf(1f)))
        assertNull(cosineFaceSimilarity(floatArrayOf(Float.NaN), floatArrayOf(1f)))
        assertNull(cosineFaceSimilarity(floatArrayOf(0f), floatArrayOf(1f)))
    }
}
