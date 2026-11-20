package com.aislebyte.mira.photos

import java.util.Locale

// Labels from the bundled ML Kit base classifier. Broad labels like Sky, Building or
// Tree alone do not identify a landscape. A document label overrides a scenic label.
private val travelScenes = setOf(
    "aquarium", "beach", "bridge", "camping", "castle", "cathedral", "cave", "church",
    "cliff", "desert", "dune", "ferris wheel", "forest", "glacier", "iceberg", "jungle",
    "lake", "monument", "mountain", "palace", "park", "pier", "reef", "river", "ruins",
    "skyline", "statue", "sunset", "temple", "tower", "volcano", "waterfall",
)
private val nonPhotoLabels = setOf("screenshot", "receipt", "menu", "poster", "paper", "newspaper", "comics")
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
        if (label in travelScenes && confidence >= 0.65f) scenic = true
    }
    return scenic
}
