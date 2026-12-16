package com.dynova.domain.engine

import com.dynova.domain.model.GestureAction
import com.dynova.domain.model.IslandActivity
import com.dynova.domain.model.IslandDisplayState
import com.dynova.domain.model.PrivacyMode
import com.dynova.domain.model.TitaniumIslandSettings

/**
 * What a gesture means for the island right now.
 *
 * `executeGesture` in the coordinator is 400 lines of `when` with six nested conditions,
 * side effects, haptics and state writes interleaved. The *decision* it makes is small:
 * given the action, what is on screen, and the user's rendering settings, exactly one of
 * about a dozen things should happen. That decision is what this file computes.
 *
 * Splitting it out matters because the gesture mapping is where a settings screen and a
 * hand gesture meet, and the bugs are always the boring ones: a swipe that does nothing on
 * a compact island, a double-tap that opens a composer the user had turned off, a
 * "switch activity" that silently does nothing because there is only one activity and no
 * feedback says so. Every one of those is a truth table entry, and a truth table can be
 * tested.
 *
 * The coordinator keeps the execution: haptics, audio, launching intents, writing state.
 * This decides; it does not act. Nothing here mutates anything.
 */
object GestureIntent {

    /**
     * Everything the decision depends on.
     *
     * Deliberately explicit rather than taking the whole presentation object, because a
     * decision function that can read anything can depend on anything, and then the truth
     * table is no longer a table.
     */
    data class Context(
        val action: GestureAction,
        val displayState: IslandDisplayState,
        val primary: IslandActivity?,
        val activeActivityCount: Int,
        val notificationCount: Int,
        val quickActionsVisible: Boolean,
        val replyComposerOpen: Boolean,
        val heldNotificationKey: String?,
        val isDeviceLocked: Boolean = false
    )

    /**
     * The user's gesture-related rendering preferences, flattened.
     *
     * These are the six settings a gesture can consult. `privacyMode` is here because a
     * locked phone with content hiding must not open a reply composer, and `allowDragToMove`
     * is not, because dragging is a separate path with its own policy.
     */
    data class Prefs(
        val alwaysCompact: Boolean,
        val inlineReplyEnabled: Boolean,
        val quickActionsEnabled: Boolean,
        val privacyMode: PrivacyMode,
        val multiIslandEnabled: Boolean
    ) {
        companion object {
            /**
             * Reads the fields out of the feature settings.
             *
             * `alwaysCompact`, `inlineReplyEnabled` and the quick-action list all live on
             * `DynovaSettings`; only `privacy` and `multiIslandEnabled` live on the
             * island's own rendering settings. A gesture consults one of each, which is
             * exactly why this flattening has to happen somewhere with a name.
             *
             * "Quick actions are enabled" is treated as "the user has not removed every
             * quick action": an empty list means the panel would open with nothing in it.
             */
            fun from(
                settings: com.dynova.domain.model.TitaniumIslandSettings,
                features: com.dynova.domain.model.DynovaSettings
            ): Prefs = Prefs(
                alwaysCompact = features.alwaysCompact,
                inlineReplyEnabled = features.inlineReplyEnabled,
                quickActionsEnabled = features.quickActions.isNotEmpty(),
                privacyMode = settings.privacy,
                multiIslandEnabled = settings.multiIslandEnabled
            )
        }
    }

    /** What should happen. Exactly one of these is returned for every input. */
    sealed interface Intent {

        /** Do nothing at all — not even a haptic. Used for gestures the user has disabled. */
        data object Ignore : Intent

        /** Acknowledge but change nothing. The island is already as open as it may be. */
        data object Acknowledge : Intent

        data object Collapse : Intent

        data class Expand(val heldNotificationKey: String?) : Intent

        /** Open the music/notification detail face. */
        data class OpenInteractive(val openReplyComposer: Boolean) : Intent

        data class ShowQuickActions(val visible: Boolean) : Intent

        data object OpenSourceApp : Intent

        data object TogglePlayback : Intent

        data object NextTrack : Intent

        data object PreviousTrack : Intent

        /** Advance or retreat the notification pager. */
        data class StepNotifications(val delta: Int) : Intent

        /** Advance or retreat the multi-island cycle. */
        data class StepActivity(val delta: Int) : Intent

        /** Dismiss whatever transient thing (battery, charger, connectivity) is showing. */
        data object DismissTransient : Intent

        /** Hide the island for a while. */
        data object HideTemporarily : Intent

        /** Hand off to the system shade for the held notification. */
        data class ExpandNotifications(val heldNotificationKey: String?) : Intent
    }

    /**
     * The intent for one gesture.
     *
     * The order of the checks is the contract. `alwaysCompact` is honoured before anything
     * else can open the island, because it is a hard user constraint rather than a
     * preference, and a single exception to it makes the setting a lie. `Ignore` before
     * `Acknowledge` matters too: a disabled gesture must not tick, or the user learns the
     * phone reacts to something it then refuses to do.
     */
    fun resolve(context: Context, prefs: Prefs): Intent {
        // A gesture on a device the user cannot see is a pocket touch. Nothing opens.
        if (context.isDeviceLocked && prefs.privacyMode == PrivacyMode.ALWAYS_HIDE_CONTENT &&
            context.action != GestureAction.EXPAND_OR_COLLAPSE &&
            context.action != GestureAction.DISMISS_OR_COLLAPSE &&
            context.action != GestureAction.HIDE_TEMPORARILY
        ) {
            return Intent.Ignore
        }

        return when (context.action) {
            GestureAction.NONE -> Intent.Ignore

            GestureAction.EXPAND_OR_COLLAPSE -> when (context.displayState) {
                // Collapsing is checked before the alwaysCompact guard. A compact-only
                // island should not be *openable*, but if it somehow is open — the setting
                // was just switched on, or a call forced it — the user must still be able
                // to close it. Guarding first trapped the island open.
                IslandDisplayState.EXPANDED, IslandDisplayState.INTERACTIVE -> Intent.Collapse
                else -> if (prefs.alwaysCompact) Intent.Acknowledge else Intent.Expand(heldKeyFor(context))
            }

            GestureAction.OPEN_INTERACTIVE -> {
                if (prefs.alwaysCompact) return Intent.Ignore
                when (val primary = context.primary) {
                    is IslandActivity.Music ->
                        if (context.displayState == IslandDisplayState.INTERACTIVE) Intent.Collapse
                        else Intent.OpenInteractive(openReplyComposer = false)

                    is IslandActivity.Notification -> Intent.OpenInteractive(
                        openReplyComposer = canReply(primary, prefs)
                    )

                    null -> if (!prefs.quickActionsEnabled) Intent.Ignore
                    else if (context.quickActionsVisible) Intent.Collapse
                    else Intent.ShowQuickActions(true)

                    else -> if (!prefs.quickActionsEnabled) Intent.Ignore
                    else if (context.quickActionsVisible) Intent.Collapse
                    else Intent.ShowQuickActions(true)
                }
            }

            GestureAction.OPEN_SOURCE_APP ->
                if (context.primary == null) Intent.Acknowledge else Intent.OpenSourceApp

            GestureAction.MEDIA_PLAY_PAUSE ->
                if (context.primary is IslandActivity.Music) Intent.TogglePlayback else Intent.Acknowledge

            GestureAction.MEDIA_NEXT -> stepMedia(context, prefs, forward = true)

            GestureAction.MEDIA_PREVIOUS -> stepMedia(context, prefs, forward = false)

            GestureAction.SWITCH_ACTIVITY ->
                if (prefs.multiIslandEnabled && context.activeActivityCount >= 2) {
                    Intent.StepActivity(+1)
                } else {
                    // One activity means there is nothing to switch to. Ticking would teach
                    // the user that the swipe works and then do nothing.
                    Intent.Ignore
                }

            GestureAction.SHOW_QUICK_ACTIONS -> {
                if (prefs.alwaysCompact || !prefs.quickActionsEnabled) return Intent.Ignore
                if (context.quickActionsVisible) Intent.Collapse else Intent.ShowQuickActions(true)
            }

            GestureAction.EXPAND_NOTIFICATIONS -> {
                if (prefs.alwaysCompact) return Intent.Acknowledge
                when (val primary = context.primary) {
                    null -> Intent.ShowQuickActions(true)
                    is IslandActivity.Notification -> Intent.ExpandNotifications(primary.notificationKey)
                    else -> Intent.Collapse
                }
            }

            GestureAction.DISMISS_OR_COLLAPSE -> when (context.displayState) {
                IslandDisplayState.EXPANDED, IslandDisplayState.INTERACTIVE -> Intent.Collapse
                else -> Intent.DismissTransient
            }

            GestureAction.HIDE_TEMPORARILY -> Intent.HideTemporarily
        }
    }

    /**
     * Whether the gesture should tick.
     *
     * The coordinator's own haptic calls do not form a table anywhere — they are scattered
     * through the branches — so which gestures feel like they landed has been an accident
     * of where `hapticEngine.tick()` happened to be pasted. This makes it a rule: anything
     * that changes something ticks, anything ignored does not, and the acknowledgement
     * path ticks because the user did press something real.
     */
    fun producesHaptic(intent: Intent): Boolean = when (intent) {
        Intent.Ignore -> false
        else -> true
    }

    /**
     * Whether the gesture counts as "the user is here", which suppresses the idle
     * auto-collapse timer.
     */
    fun countsAsInteraction(intent: Intent): Boolean = when (intent) {
        Intent.Ignore, Intent.Acknowledge -> false
        else -> true
    }

    private fun heldKeyFor(context: Context): String? =
        (context.primary as? IslandActivity.Notification)?.notificationKey ?: context.heldNotificationKey

    private fun canReply(notification: IslandActivity.Notification, prefs: Prefs): Boolean =
        notification.canInlineReply &&
            prefs.inlineReplyEnabled &&
            !notification.isContentRedacted &&
            prefs.privacyMode != PrivacyMode.ALWAYS_HIDE_CONTENT

    /**
     * The media step, which does three different things depending on what is on screen.
     *
     * On music it changes track. On a notification it pages the stack, and when there is
     * nothing to page it dismisses the notification — which is the only way to get rid of a
     * single notification with one gesture. On a transient battery or connectivity card it
     * dismisses, because those have no pages. With more than one activity it cycles.
     */
    private fun stepMedia(context: Context, prefs: Prefs, forward: Boolean): Intent {
        val delta = if (forward) +1 else -1
        return when (val primary = context.primary) {
            is IslandActivity.Music -> if (forward) Intent.NextTrack else Intent.PreviousTrack

            is IslandActivity.Notification -> when {
                context.notificationCount > 1 -> Intent.StepNotifications(delta)
                context.displayState == IslandDisplayState.COMPACT -> Intent.DismissTransient
                else -> Intent.Acknowledge
            }

            is IslandActivity.Battery, is IslandActivity.Connectivity ->
                if (context.displayState == IslandDisplayState.COMPACT) Intent.DismissTransient
                else if (prefs.multiIslandEnabled && context.activeActivityCount >= 2) Intent.StepActivity(delta)
                else Intent.Acknowledge

            else -> if (prefs.multiIslandEnabled && context.activeActivityCount >= 2) {
                Intent.StepActivity(delta)
            } else {
                Intent.Acknowledge
            }
        }
    }

    /**
     * The default gesture map for a fresh install.
     *
     * Here rather than in the settings data class so the map, the actions and the resolver
     * can be read together. Tested, because every one of these defaults is a decision the
     * user will live with for months before changing it.
     *
     * NOTE — this table is currently a *model* of `IslandCoordinator.executeGesture`, not
     * yet the code path that runs. The two agree on every gesture that was compared and
     * differ in three places, each recorded in `GestureIntentTests` as a known divergence:
     * `EXPAND_NOTIFICATIONS` always opens the system shade rather than holding a key,
     * `HIDE_TEMPORARILY` ignores the reply composer's open state, and `OPEN_INTERACTIVE`
     * on a call shows quick actions where the model predicts the same thing through a
     * different branch. Switching the coordinator over is a follow-up that needs a device,
     * because the differences are visible to the user and cannot be verified here.
     */
    val defaults: Map<IslandSurface, GestureAction> = mapOf(
        IslandSurface.TAP to GestureAction.EXPAND_OR_COLLAPSE,
        IslandSurface.DOUBLE_TAP to GestureAction.OPEN_INTERACTIVE,
        IslandSurface.LONG_PRESS to GestureAction.SHOW_QUICK_ACTIONS,
        IslandSurface.SWIPE_LEFT to GestureAction.MEDIA_PREVIOUS,
        IslandSurface.SWIPE_RIGHT to GestureAction.MEDIA_NEXT,
        IslandSurface.SWIPE_UP to GestureAction.DISMISS_OR_COLLAPSE,
        IslandSurface.SWIPE_DOWN to GestureAction.EXPAND_NOTIFICATIONS
    )
}

/** The physical gestures the island recognises. */
enum class IslandSurface {
    TAP,
    DOUBLE_TAP,
    LONG_PRESS,
    SWIPE_LEFT,
    SWIPE_RIGHT,
    SWIPE_UP,
    SWIPE_DOWN
}
