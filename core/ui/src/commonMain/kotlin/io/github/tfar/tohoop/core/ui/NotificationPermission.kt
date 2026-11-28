package io.github.tfar.tohoop.core.ui

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * The system permission to show notifications. Android 13 and later ask the user at runtime
 * (AGENTS.md §7.4); request it in context, after the user turns notifications on.
 */
public interface NotificationPermission {
    public fun isGranted(): Boolean

    /** Asks the user if needed. Returns true if notifications may be shown. */
    public suspend fun request(): Boolean
}

/** Platforms without a runtime permission, such as desktop. */
public object NoPermissionNeeded : NotificationPermission {
    override fun isGranted(): Boolean = true

    override suspend fun request(): Boolean = true
}

/** The platform's notification permission. The Android activity provides its own. */
public val LocalNotificationPermission: androidx.compose.runtime.ProvidableCompositionLocal<NotificationPermission> =
    staticCompositionLocalOf { NoPermissionNeeded }
