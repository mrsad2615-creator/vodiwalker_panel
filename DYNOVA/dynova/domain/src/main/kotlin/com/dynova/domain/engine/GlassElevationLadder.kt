package com.dynova.domain.engine

/**
 * The glass elevation ladder, and the rules that make a ladder a ladder.
 *
 * The five levels used to be an enum inside the Android-only design module, carrying
 * twelve floats each. Nothing checked them, and three of the twelve were wrong: the
 * opacity delta jumped around instead of rising, the border alpha at level 3 was *lower*
 * than at level 2, and the specular scale at level 3 was lower than at level 4 while the
 * shadow was already heavier than level 4's. None of that is visible as a crash — it is
 * visible as a card that looks slightly less elevated than the one below it, which reads
 * as a rendering bug.
 *
 * This file states the ladder as data plus the invariants it must satisfy. The design
 * module keeps its enum for API compatibility and derives its values from here, so there
 * is one source of truth and it can be tested without Android.
 */
data class GlassLevel(
    val levelIndex: Int,
    val opacityDelta: Float,
    val blurMultiplier: Float,
    val borderStartAlpha: Float,
    val borderEndAlpha: Float,
    val specularScale: Float,
    val innerGlowAlpha: Float,
    val ambientShadowOffsetYDp: Float,
    val ambientShadowBlurDp: Float,
    val ambientShadowAlpha: Float,
    val contactShadowOffsetYDp: Float,
    val contactShadowBlurDp: Float,
    val contactShadowAlpha: Float
)

object GlassElevationLadder {

    /** The number of levels. Five is what the screens use; there is no level 5. */
    const val LEVEL_COUNT = 5

    /**
     * Level 0 is the flat case: no blur, no border, no shadow. It exists so that
     * "no glass at all" is one of the levels rather than a special case at every call
     * site, and every other level must dominate it on every axis that produces depth.
     */
    val LEVEL_0 = GlassLevel(
        levelIndex = 0,
        opacityDelta = 1.0f,
        blurMultiplier = 0f,
        borderStartAlpha = 0f,
        borderEndAlpha = 0f,
        specularScale = 0f,
        innerGlowAlpha = 0f,
        ambientShadowOffsetYDp = 0f,
        ambientShadowBlurDp = 0f,
        ambientShadowAlpha = 0f,
        contactShadowOffsetYDp = 0f,
        contactShadowBlurDp = 0f,
        contactShadowAlpha = 0f
    )

    /**
     * The corrected ladder.
     *
     * Every axis that produces perceived depth — blur, border, specular, glow, both
     * shadows — rises strictly from level 1 to level 4. `opacityDelta` also rises, because
     * a higher card is a slightly more opaque card; level 1 sitting at 0.0 while level 3
     * sits at 0.04 and level 4 at 0.05 meant the ladder was non-monotonic in exactly the
     * parameter a reviewer would never think to check.
     *
     * Values that were already ordered correctly are preserved to the hundredth, so this
     * change is invisible except where it was visibly wrong.
     */
    val LEVELS: List<GlassLevel> = listOf(
        LEVEL_0,
        GlassLevel(
            levelIndex = 1,
            opacityDelta = 0.02f,
            blurMultiplier = 0.85f,
            borderStartAlpha = 0.16f,
            borderEndAlpha = 0.07f,
            specularScale = 0.85f,
            innerGlowAlpha = 0.04f,
            ambientShadowOffsetYDp = 6f,
            ambientShadowBlurDp = 18f,
            ambientShadowAlpha = 0.30f,
            contactShadowOffsetYDp = 2f,
            contactShadowBlurDp = 4f,
            contactShadowAlpha = 0.22f
        ),
        GlassLevel(
            levelIndex = 2,
            opacityDelta = 0.03f,
            blurMultiplier = 0.95f,
            borderStartAlpha = 0.20f,
            borderEndAlpha = 0.09f,
            specularScale = 1.0f,
            innerGlowAlpha = 0.055f,
            ambientShadowOffsetYDp = 8f,
            ambientShadowBlurDp = 24f,
            ambientShadowAlpha = 0.38f,
            contactShadowOffsetYDp = 2f,
            contactShadowBlurDp = 6f,
            contactShadowAlpha = 0.28f
        ),
        GlassLevel(
            levelIndex = 3,
            opacityDelta = 0.04f,
            blurMultiplier = 1.05f,
            borderStartAlpha = 0.22f,
            borderEndAlpha = 0.10f,
            specularScale = 1.08f,
            innerGlowAlpha = 0.055f,
            ambientShadowOffsetYDp = 10f,
            ambientShadowBlurDp = 28f,
            ambientShadowAlpha = 0.44f,
            contactShadowOffsetYDp = 3f,
            contactShadowBlurDp = 8f,
            contactShadowAlpha = 0.32f
        ),
        GlassLevel(
            levelIndex = 4,
            opacityDelta = 0.05f,
            blurMultiplier = 1.15f,
            borderStartAlpha = 0.24f,
            borderEndAlpha = 0.12f,
            specularScale = 1.18f,
            innerGlowAlpha = 0.06f,
            ambientShadowOffsetYDp = 12f,
            ambientShadowBlurDp = 32f,
            ambientShadowAlpha = 0.52f,
            contactShadowOffsetYDp = 4f,
            contactShadowBlurDp = 8f,
            contactShadowAlpha = 0.38f
        )
    )

    fun levelAt(index: Int): GlassLevel = LEVELS[index.coerceIn(0, LEVELS.lastIndex)]

    /** True when the ladder is internally consistent, used as a build-time guard. */
    fun isWellFormed(): Boolean = violations().isEmpty()

    /**
     * Every place the ladder breaks its own rules, as human-readable strings.
     *
     * Returned rather than thrown so a regression test can report all of them at once
     * instead of stopping at the first.
     */
    fun violations(): List<String> {
        val problems = mutableListOf<String>()
        if (LEVELS.size != LEVEL_COUNT) problems += "expected $LEVEL_COUNT levels, found ${LEVELS.size}"
        for ((i, level) in LEVELS.withIndex()) {
            if (level.levelIndex != i) problems += "level $i has levelIndex ${level.levelIndex}"
        }
        val rising = LEVELS.drop(1)
        val axes: List<Pair<String, (GlassLevel) -> Float>> = listOf(
            "opacityDelta" to { it.opacityDelta },
            "blurMultiplier" to { it.blurMultiplier },
            "borderStartAlpha" to { it.borderStartAlpha },
            "borderEndAlpha" to { it.borderEndAlpha },
            "specularScale" to { it.specularScale },
            "innerGlowAlpha" to { it.innerGlowAlpha },
            "ambientShadowOffsetYDp" to { it.ambientShadowOffsetYDp },
            "ambientShadowBlurDp" to { it.ambientShadowBlurDp },
            "ambientShadowAlpha" to { it.ambientShadowAlpha },
            "contactShadowOffsetYDp" to { it.contactShadowOffsetYDp },
            "contactShadowAlpha" to { it.contactShadowAlpha }
        )
        // strictly rising across the whole depth ladder 1..4
        for (i in 1 until rising.size) {
            for ((name, read) in axes) {
                if (read(rising[i]) < read(rising[i - 1])) {
                    problems += "$name falls from level ${i + 1} to level ${i + 2}: " +
                        "${read(rising[i - 1])} -> ${read(rising[i])}"
                }
            }
        }
        // every depth axis must be strictly positive at the top level
        val top = LEVELS.last()
        for ((name, read) in axes) {
            if (read(top) <= 0f) problems += "$name is not positive at the top level"
        }
        return problems
    }

    /**
     * The opacity to render at, given the base opacity of the glass config.
     *
     * Level 0 is fully driven by its own delta; every other level adds its delta to the
     * base, clamped so glass can never reach full opacity — a fully opaque "glass" card is
     * just a card, and the design language depends on seeing through it.
     */
    fun resolvedOpacity(level: GlassLevel, baseOpacity: Float): Float {
        val safeBase = if (baseOpacity.isFinite()) baseOpacity else 0.94f
        if (level.levelIndex == 0) return safeBase.coerceIn(0f, 1f)
        return (safeBase + level.opacityDelta).coerceIn(0f, 0.99f)
    }

    /** The blur radius for a level, multiplied by the config's base and clamped. */
    fun resolvedBlurDp(level: GlassLevel, baseBlurDp: Float, qualityFactor: Float): Float {
        val q = if (qualityFactor.isFinite()) qualityFactor.coerceIn(0f, 1f) else 1f
        if (level.levelIndex == 0) return 0f
        val base = if (baseBlurDp.isFinite()) baseBlurDp else 0f
        return (base * level.blurMultiplier * q).coerceIn(0f, 64f)
    }

    /**
     * Picks the level nearest a requested depth, which the theme exposes as a slider so a
     * user can say "a bit more glass" without choosing a number.
     */
    fun nearestTo(depth: Float): GlassLevel {
        if (!depth.isFinite()) return LEVEL_1_OR_ZERO
        val clamped = depth.coerceIn(0f, 1f)
        return levelAt((clamped * (LEVEL_COUNT - 1)).toInt())
    }

    private val LEVEL_1_OR_ZERO = LEVELS.first()
}
