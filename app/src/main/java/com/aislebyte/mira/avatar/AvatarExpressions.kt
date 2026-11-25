package com.aislebyte.mira.avatar

enum class AvatarExpression(val direction: String) {
    SMILE("a small, friendly closed-mouth smile with relaxed eyes"),
    HORROR_NEUTRAL("an eerily still, blank expression with a fixed direct stare, relaxed eyebrows and closed unsmiling lips"),
}

fun interface AvatarExpressionGenerator {
    suspend fun generate(reference: AvatarImage, expression: AvatarExpression): AvatarImage
}

interface AvatarExpressionStore {
    suspend fun loadExpressions(reference: AvatarImage): Map<AvatarExpression, AvatarImage>
    suspend fun saveExpressions(reference: AvatarImage, images: Map<AvatarExpression, AvatarImage>)
}
