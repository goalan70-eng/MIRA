package com.aislebyte.mira.photos

import java.util.Locale

// Labels from the bundled ML Kit base classifier. Broad labels like Sky, Building or
// Tree alone do not identify a landscape. A document label overrides a scenic label.
private val travelScenes = setOf(
    "amusement park", "aquarium", "bay", "beach", "boat", "bridge", "cable car", "camping",
    "canyon", "castle", "cathedral", "cave", "church", "cityscape", "cliff", "coast",
    "cottage", "desert", "dune", "ferris wheel", "ferry", "festival", "field", "fireworks",
    "forest", "fountain", "garden", "glacier", "harbor", "hiking", "hill", "iceberg", "island",
    "jungle", "lake", "landmark", "landscape", "lighthouse", "marina", "meadow", "monument",
    "mountain", "museum", "nature", "ocean", "orchard", "pagoda", "palace", "park", "pavilion",
    "picnic", "pier", "plaza", "pond", "rainbow", "reef", "resort", "river", "ruins",
    "sailboat", "scenery", "sea", "seascape", "ship", "shore", "shrine", "skiing", "skyline",
    "snow", "stadium", "statue", "sunrise", "sunset", "temple", "tourism", "tower", "trail",
    "travel", "vacation", "valley", "village", "vineyard", "volcano", "waterfall", "wilderness",
    "windmill", "woodland", "zoo",
)
private val nonPhotoLabels = setOf("screenshot", "receipt", "menu", "poster", "paper", "newspaper", "comics", "document", "text", "font")
private val nonPhotoName = Regex(
    """(?:^|[^a-z])(?:screens?[ _-]?(?:shot|capture)s?|receipts?|scans?|invoices?)(?:[^a-z]|$)|스크린\s*샷|화면\s*(?:캡처|캡쳐)|영수증|문서\s*스캔""",
    RegexOption.IGNORE_CASE,
)

internal fun excludedQuizFile(pathOrName: String): Boolean = nonPhotoName.containsMatchIn(pathOrName)

internal fun isTravelQuizScene(labels: List<Pair<String, Float>>): Boolean {
    var scenic = false
    for ((name, confidence) in labels) {
        val label = name.lowercase(Locale.ROOT)
        if (label in nonPhotoLabels && confidence >= 0.60f) return false
        if (label in travelScenes && confidence >= 0.60f) scenic = true
    }
    return scenic
}

/**
 * Fallback classifier used only when an iterative full-gallery search cannot fill the requested
 * question count with strict travel scenery alone. Still excludes screenshots, documents,
 * printed text and unlabeled/blank frames, while allowing real-life memory photographs.
 */
internal fun isGeneralMemoryPhotoScene(labels: List<Pair<String, Float>>): Boolean {
    if (labels.isEmpty()) return false
    var hasStrongPhotoSubject = false
    for ((name, confidence) in labels) {
        val label = name.lowercase(Locale.ROOT)
        if (label in nonPhotoLabels && confidence >= 0.55f) return false
        if (confidence >= 0.65f) hasStrongPhotoSubject = true
    }
    return hasStrongPhotoSubject
}
