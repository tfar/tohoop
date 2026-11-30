package io.github.tfar.tohoop.core.data

/** Secrets such as app passwords. Platform stores use Android Keystore or the OS keychain (AGENTS.md §7.4). */
public interface CredentialStore {
    public suspend fun save(
        key: String,
        secret: String,
    )

    public suspend fun load(key: String): String?

    public suspend fun delete(key: String)
}

/** Battery state of the device. [SyncPolicy] uses it to skip timed syncs. */
public fun interface PowerState {
    /** True if the OS reports power save (battery saver, low power) mode. False if unknown. */
    public fun isPowerSaveMode(): Boolean

    /** True if the device runs on battery, not on a charger or mains power. False if unknown. */
    public fun isOnBattery(): Boolean = false
}

/** Facts about the running platform. */
public data class PlatformInfo(
    /** Shown in the device list, for example "Android" or "macOS". Not a personal name. */
    val name: String,
    /** Version of the operating system, for the About screen. Empty if unknown. */
    val osVersion: String = "",
    /** The app can keep running in a system tray (desktop with tray support, ADR-0025). */
    val supportsTray: Boolean = false,
)
