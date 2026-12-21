package com.dynova.notifications

 /** Routing only; users' focus, privacy and per-app filters remain authoritative. */
object NotificationRoutingPolicy {
    @Suppress("UNUSED_PARAMETER")
    fun acceptForRouting(packageName: String, ownPackageName: String, flags: Int): Boolean =
        packageName.isNotBlank() && packageName != ownPackageName
}
