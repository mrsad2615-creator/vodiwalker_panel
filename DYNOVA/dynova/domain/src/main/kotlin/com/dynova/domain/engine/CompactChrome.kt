package com.dynova.domain.engine

import kotlin.math.max

/**
 * What the compact capsule is allowed to show.
 *
 * The collapsed capsule is the most-seen surface in the product — it is on screen far more
 * often than anything else — and until now it was designed as if it were a small dashboard.
 * Its colours do not come from the theme at all: they are hardcoded signal constants, so on
 * a greyscale theme the capsule turns amber for a timer, coral for a low battery, violet for
 * a silent ringer, and draws a violet-to-ice gradient for a volume bar. None of that
 * information is *in* the colour. It is decoration wearing the costume of meaning.
 *
 * This module is the rule that replaces the costume. Three principles, each of which is a
 * statement about what the capsule is for rather than about how it should look:
 *
 *  1. **The capsule answers one question.** Not five. A timer's capsule answers "how long
 *     left"; it does not also report the battery, the ringer state and whether music is
 *     playing. Everything else lives one tap away in the expanded card.
 *
 *  2. **An icon carries identity; a number carries quantity.** Together they are the whole
 *     content. Text that repeats what the icon already said is removed, because at 5 mm tall
 *     every character costs a pixel of something more useful.
 *
 *  3. **Colour is a limited resource, not a decoration budget.** At most one semantic colour
 *     may appear, only when it changes what the user does — a low battery is red because it
 *     is actionable, a playing track is not blue because it is not. Under the monotone
 *     policy the count is zero and everything resolves to the theme's own foreground ramp.
 *
 * The rules below are the consequence: they decide, per activity, which slot holds what, and
 * what gets dropped first when the capsule is too narrow to hold it.
 */
object CompactChrome {

    // ---- what may be drawn -------------------------------------------------------------

    /**
     * The kinds of content a compact slot may hold.
     *
     * Deliberately few. Every kind added here has to justify itself against [ICON] and
     * [VALUE], which between them cover identity and quantity and are therefore enough for
     * every activity the island has.
     */
    enum class SlotKind {
        /** A glyph that identifies the activity. Always permitted. */
        ICON,

        /** A short number or duration: the quantity the capsule exists to report. */
        VALUE,

        /**
         * A short label. Permitted only when it is the *only* way to identify the activity —
         * a Bluetooth device name, a call participant — and only when there is room.
         */
        LABEL,

        /**
         * An animated indicator: a waveform, a vinyl disc, a progress bar, a pulsing dot.
         *
         * Permitted only under the expressive policy, and never as the only content: it may
         * accompany a value but never replace one, because motion that carries no number is
         * motion that carries no information.
         */
        DECORATION
    }

    /** One slot in the capsule. */
    data class Slot(val kind: SlotKind, val content: String? = null) {
        init {
            require(kind == SlotKind.ICON || kind == SlotKind.DECORATION || !content.isNullOrBlank()) {
                "a ${kind.name} slot needs content"
            }
            require(kind != SlotKind.LABEL || content == null || content.length <= MAX_LABEL_CHARS) {
                "a label of ${content?.length} characters is not a compact label"
            }
        }

        /** True when this slot carries information a user can act on. */
        val isInformative: Boolean
            get() = kind == SlotKind.ICON || kind == SlotKind.VALUE || kind == SlotKind.LABEL
    }

    /** The longest a label may be before it stops being compact. */
    const val MAX_LABEL_CHARS = 18

    /**
     * The tone a capsule may use.
     *
     * Four, not eight. The existing signal palette has ten colours and uses them for
     * identity — orange means timer, coral means low battery — which is a legend the user has
     * to learn. Tone here means *consequence*: how urgently the user should act.
     */
    enum class Tone {
        /** Nothing to do. Resolves to the theme's headline colour. */
        NEUTRAL,

        /** Working as intended, worth a glance. Resolves to the theme's secondary colour. */
        AFFIRMATIVE,

        /** Needs attention soon. The only tone that may use a semantic colour. */
        CAUTION,

        /** Needs attention now. May use a semantic colour even under the monotone policy,
         *  because a battery at three percent is not a matter of taste. */
        CRITICAL
    }

    /**
     * How much the capsule may express.
     *
     * Two policies rather than a slider, because a slider over this would produce states
     * nobody designed for. [MONOCHROME] is the default.
     */
    enum class Policy {
        /**
         * The default: the theme's own foreground ramp, no semantic colour, no decoration.
         * The capsule reports and nothing else.
         */
        MONOCHROME,

        /**
         * Colour only where it is consequence, and decoration only where it is the point —
         * a music capsule may show its waveform because the waveform *is* the report.
         */
        EXPRESSIVE
    }

    // ---- the rule table ----------------------------------------------------------------

    /**
     * What an activity's compact capsule reports.
     *
     * The single question each activity answers is stated for each, because writing it down
     * is what stops the capsule drifting back into a dashboard.
     */
    fun questionFor(activity: CompactActivity): String = when (activity) {
        CompactActivity.IDLE -> "What time is it?"
        CompactActivity.MUSIC -> "What is playing, and is it playing?"
        CompactActivity.CALL -> "Who is calling, or how long on the line?"
        CompactActivity.TIMER -> "How long is left?"
        CompactActivity.BATTERY -> "How much charge, and is it charging?"
        CompactActivity.CONNECTIVITY -> "What did the device just do?"
        CompactActivity.NOTIFICATION -> "What arrived, and from whom?"
    }

    /** The activities the compact capsule can represent. */
    enum class CompactActivity {
        IDLE, MUSIC, CALL, TIMER, BATTERY, CONNECTIVITY, NOTIFICATION
    }

    /**
     * The slots an activity uses, before width constraints are applied.
     *
     * Order is left-to-right: leading first. The table is the design, in one place, which is
     * the difference between this and eight composables each deciding for themselves.
     */
    fun slotsFor(
        activity: CompactActivity,
        policy: Policy = Policy.MONOCHROME,
        leading: String? = null,
        trailing: String? = null
    ): List<Slot> {
        val expressive = policy == Policy.EXPRESSIVE
        return when (activity) {
            CompactActivity.IDLE -> listOf(
                Slot(SlotKind.VALUE, leading ?: "--:--"),
                Slot(SlotKind.ICON)
            )

            // Music is the one activity where decoration is the report: a waveform tells a
            // user the track is playing without them reading anything.
            CompactActivity.MUSIC -> buildList {
                add(Slot(SlotKind.ICON))
                if (trailing != null) add(Slot(SlotKind.VALUE, trailing))
                if (expressive) add(Slot(SlotKind.DECORATION))
            }

            CompactActivity.CALL -> buildList {
                add(Slot(SlotKind.ICON))
                if (leading != null) add(Slot(SlotKind.LABEL, leading.take(MAX_LABEL_CHARS)))
                if (trailing != null) add(Slot(SlotKind.VALUE, trailing))
            }

            // A timer's ring is decoration: the number is the answer, and the ring only
            // repeats it. Under the monotone policy it goes.
            CompactActivity.TIMER -> buildList {
                add(Slot(SlotKind.ICON))
                if (trailing != null) add(Slot(SlotKind.VALUE, trailing))
                if (expressive) add(Slot(SlotKind.DECORATION))
            }

            CompactActivity.BATTERY -> listOf(
                Slot(SlotKind.ICON),
                Slot(SlotKind.VALUE, trailing ?: "--%")
            )

            CompactActivity.CONNECTIVITY -> buildList {
                add(Slot(SlotKind.ICON))
                if (trailing != null) add(Slot(SlotKind.VALUE, trailing))
            }

            CompactActivity.NOTIFICATION -> buildList {
                add(Slot(SlotKind.ICON))
                if (leading != null) add(Slot(SlotKind.LABEL, leading.take(MAX_LABEL_CHARS)))
                if (trailing != null && trailing != "1") add(Slot(SlotKind.VALUE, trailing))
            }
        }
    }

    // ---- tone --------------------------------------------------------------------------

    /**
     * The tone a battery level implies.
     *
     * The thresholds are the ones the rest of the system already uses, referenced rather
     * than restated, because two copies of "low battery" is how a capsule and a card end up
     * disagreeing about the same phone.
     */
    fun batteryTone(percent: Int, charging: Boolean): Tone = when {
        percent <= 5 -> Tone.CRITICAL
        percent <= BatteryInsightPolicy.LOW_PERCENT && !charging -> Tone.CAUTION
        charging -> Tone.AFFIRMATIVE
        else -> Tone.NEUTRAL
    }

    /** The tone a timer implies: a finished timer is the one thing that interrupts. */
    fun timerTone(finished: Boolean, running: Boolean): Tone = when {
        finished -> Tone.CRITICAL
        running -> Tone.NEUTRAL
        else -> Tone.NEUTRAL
    }

    /** The tone a call implies. */
    fun callTone(ringing: Boolean, muted: Boolean): Tone = when {
        ringing -> Tone.AFFIRMATIVE
        muted -> Tone.CAUTION
        else -> Tone.NEUTRAL
    }

    /** The tone a connectivity event implies. */
    fun connectivityTone(silenced: Boolean, hasBattery: Boolean): Tone = when {
        silenced -> Tone.CAUTION
        hasBattery -> Tone.AFFIRMATIVE
        else -> Tone.NEUTRAL
    }

    /**
     * Whether a tone may actually use a colour under a policy.
     *
     * The rule that makes the monotone capsule monotone: only consequence earns colour, and
     * only [Tone.CRITICAL] earns it under any policy — a battery at three percent is not a
     * matter of taste, while an orange timer ring is.
     */
    fun allowsColour(tone: Tone, policy: Policy): Boolean = when (policy) {
        Policy.EXPRESSIVE -> tone != Tone.NEUTRAL
        Policy.MONOCHROME -> tone == Tone.CRITICAL
    }

    /**
     * The theme role a tone resolves to when colour is not allowed.
     *
     * The whole output of the monotone policy: two roles, chosen by whether the capsule is
     * reporting a fact or asking for attention.
     */
    enum class InkRole { HEADLINE, SECONDARY, CRITICAL }

    /**
     * The role a tone takes *as the value* the capsule reports.
     *
     * The value is the reason the capsule exists, so it is never dimmer than headline except
     * where a critical tone earns the alert role. This is deliberately not the same question
     * as [inkFor]: resolving a neutral tone to secondary ink is right for a decorative glyph
     * and wrong for the number beside it, and an earlier version of this file made exactly
     * that mistake — a battery at 40 % was drawn quieter than the timestamps around it.
     */
    fun inkFor(tone: Tone, policy: Policy): InkRole = when {
        allowsColour(tone, policy) && tone == Tone.CRITICAL -> InkRole.CRITICAL
        else -> InkRole.HEADLINE
    }

    /**
     * The role a tone takes in a specific slot.
     *
     * An icon may sit back; a value may not. Under the monotone policy the icon is the
     * secondary ink and the value is the headline ink, which gives the capsule exactly two
     * levels of emphasis and no colour — the shape the design calls for.
     */
    fun inkForSlot(kind: SlotKind, tone: Tone, policy: Policy): InkRole = when {
        allowsColour(tone, policy) && tone == Tone.CRITICAL -> InkRole.CRITICAL
        kind == SlotKind.VALUE -> InkRole.HEADLINE
        kind == SlotKind.ICON -> InkRole.SECONDARY
        else -> inkFor(tone, policy)
    }

    // ---- width -------------------------------------------------------------------------

    /**
     * What to drop, in order, when the capsule is too narrow.
     *
     * A stated priority rather than a per-pill guess. Decoration first, because it is the only
     * removable thing that carries no information; then the label, because the icon already
     * identifies the activity; then precision, because "12m" is more useful than "12:04" cut
     * in half and both are more useful than an ellipsis.
     */
    enum class DropOrder { DECORATION, LABEL, PRECISION, NOTHING }

    /** The order to drop in, as a list so a test can assert the sequence. */
    val dropSequence: List<DropOrder> = listOf(
        DropOrder.DECORATION,
        DropOrder.LABEL,
        DropOrder.PRECISION
    )

    /**
     * Applies width pressure to a slot list.
     *
     * Given a measured width per slot and the space available, returns the slots that survive.
     * The result always contains the icon when there was one, because an unidentifiable
     * capsule is worse than a truncated one.
     */
    fun fit(
        slots: List<Slot>,
        widthOf: (Slot) -> Float,
        availableWidth: Float,
        gapDp: Float = 4f
    ): List<Slot> {
        if (slots.isEmpty()) return slots
        var current = slots.toList()
        fun total(list: List<Slot>): Float =
            list.sumOf { widthOf(it).toDouble() }.toFloat() + gapDp * max(0, list.size - 1)

        if (total(current) <= availableWidth) return current

        for (drop in dropSequence) {
            val target = when (drop) {
                DropOrder.DECORATION -> SlotKind.DECORATION
                DropOrder.LABEL -> SlotKind.LABEL
                DropOrder.PRECISION -> null
                DropOrder.NOTHING -> return current
            }
            if (target != null) {
                current = current.filterNot { it.kind == target }
            } else {
                // Precision is dropped by shortening the value, not by removing it. The first
                // version shortened it once to three characters and then, still too wide,
                // fell through to the icon-only fallback and threw the value away — losing
                // the number the capsule exists to report in order to keep the icon that only
                // says what the number already implies. It now shortens in steps.
                current = current.map { slot ->
                    if (slot.kind == SlotKind.VALUE && slot.content != null) {
                        val shortened = when {
                            slot.content.length > 5 -> slot.content.take(5)
                            slot.content.length > 3 -> slot.content.take(3)
                            slot.content.length > 1 -> slot.content.take(1)
                            else -> slot.content
                        }
                        slot.copy(content = shortened)
                    } else slot
                }
            }
            if (total(current) <= availableWidth) return current
        }
        // Nothing else may go. Keep the icon and the value if there is one — an icon with no
        // number has failed at the one thing a capsule is for, and overrunning by a few
        // pixels is a smaller failure than reporting nothing.
        val icon = current.firstOrNull { it.kind == SlotKind.ICON }
        val value = current.firstOrNull { it.kind == SlotKind.VALUE }
        return buildList {
            if (icon != null) add(icon)
            if (value != null) add(value)
            if (isEmpty()) current.take(1).let { addAll(it) }
        }
    }

    /**
     * The minimum width a capsule needs to be honest.
     *
     * Below this the capsule can hold an icon or a number but not both, and it should say so
     * rather than draw half of each.
     */
    fun minimumWidthFor(slots: List<Slot>, iconDp: Float = 16f, digitDp: Float = 7.5f, gapDp: Float = 4f): Float {
        if (slots.isEmpty()) return 0f
        val widths = slots.map { slot ->
            when (slot.kind) {
                SlotKind.ICON -> iconDp
                SlotKind.VALUE -> digitDp * (slot.content?.length ?: 5)
                SlotKind.LABEL -> digitDp * (slot.content?.length ?: 8) * 0.8f
                SlotKind.DECORATION -> iconDp * 1.5f
            }
        }
        return widths.sum() + gapDp * (slots.size - 1)
    }

    // ---- decoration --------------------------------------------------------------------

    /**
     * The decorations that are always refused, whatever the policy.
     *
     * A gradient is not a report. A glow is not a report. A spinning vinyl disc is charming
     * and reports nothing that a play glyph and a track title do not already report, at three
     * times the pixel cost and with a continuous animation on the most-seen surface in the
     * product.
     */
    val alwaysRefused: List<String> = listOf(
        "gradient",
        "glow",
        "halo",
        "spinning vinyl",
        "pulsing dot",
        "shadow"
    )

    /**
     * Whether a named decoration is permitted under a policy.
     *
     * Written against names rather than types so that the overlay, which cannot depend on
     * this module's types for everything, can still ask the question.
     */
    fun allowsDecoration(name: String, policy: Policy): Boolean {
        val normalised = name.lowercase()
        if (alwaysRefused.any { normalised.contains(it) }) return false
        return when (policy) {
            Policy.MONOCHROME -> false
            Policy.EXPRESSIVE -> normalised == "waveform"
        }
    }

    /** The decorations the expressive policy permits, which is a list of one. */
    val expressiveDecorations: List<String> = listOf("waveform")

    /**
     * Whether an activity may animate at all.
     *
     * Even the permitted waveform stops when it has nothing to say: a paused track does not
     * need a still waveform drawn every frame.
     */
    fun shouldAnimate(activity: CompactActivity, policy: Policy, moving: Boolean, motionAllowed: Boolean): Boolean {
        if (!motionAllowed || !moving) return false
        return policy == Policy.EXPRESSIVE && activity == CompactActivity.MUSIC
    }

    // ---- the resolved result -----------------------------------------------------------

    /** Everything the compact capsule needs to draw itself. */
    data class Composition(
        val activity: CompactActivity,
        val slots: List<Slot>,
        val tone: Tone,
        val ink: InkRole,
        val usesColour: Boolean,
        val animates: Boolean
    ) {
        /** True when the capsule is showing nothing but an icon and a value. */
        val isMinimal: Boolean
            get() = slots.all { it.kind == SlotKind.ICON || it.kind == SlotKind.VALUE }

        /** The number of distinct kinds of content, which is the capsule's density. */
        val density: Int get() = slots.map { it.kind }.toSet().size
    }

    /**
     * Resolves the whole capsule for an activity in one call.
     *
     * The order is the point: slots are chosen by the design, the tone by the state, the ink
     * by the tone and the policy, and then width is applied. A caller that does these in a
     * different order gets a capsule that is coloured for information it dropped.
     */
    fun compose(
        activity: CompactActivity,
        tone: Tone = Tone.NEUTRAL,
        policy: Policy = Policy.MONOCHROME,
        motionAllowed: Boolean = true,
        moving: Boolean = false,
        leading: String? = null,
        trailing: String? = null,
        availableWidth: Float? = null,
        widthOf: ((Slot) -> Float)? = null
    ): Composition {
        val chosen = slotsFor(activity, policy, leading, trailing)
        val fitted = if (availableWidth != null && widthOf != null) {
            fit(chosen, widthOf, availableWidth)
        } else chosen
        return Composition(
            activity = activity,
            slots = fitted,
            tone = tone,
            // The composition's headline ink is the ink of its most important slot: a value
            // if it has one, otherwise its icon. Reading it off the tone alone said
            // "secondary" for a capsule whose whole content was a number in headline ink.
            ink = fitted.firstOrNull { it.kind == SlotKind.VALUE }?.let {
                inkForSlot(SlotKind.VALUE, tone, policy)
            } ?: inkForSlot(SlotKind.ICON, tone, policy),
            usesColour = allowsColour(tone, policy),
            animates = shouldAnimate(activity, policy, moving, motionAllowed)
        )
    }

    /**
     * The policy a settings object implies.
     *
     * One conversion rather than a boolean threaded into eight composables, which is how a
     * preference ends up honoured by three of them.
     */
    fun policyFor(compactColorCoded: Boolean): Policy =
        if (compactColorCoded) Policy.EXPRESSIVE else Policy.MONOCHROME

    /**
     * Whether the capsule should show its decorative ring or bar.
     *
     * The single question the timer and volume pills each ask, in one place.
     */
    fun showsProgressDecoration(policy: Policy): Boolean = policy == Policy.EXPRESSIVE
}
