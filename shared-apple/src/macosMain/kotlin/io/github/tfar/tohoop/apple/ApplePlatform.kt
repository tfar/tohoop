package io.github.tfar.tohoop.apple

import io.github.tfar.tohoop.core.data.ImageShrinker
import io.github.tfar.tohoop.core.data.ReminderNotifier
import io.github.tfar.tohoop.core.data.SummaryNotifier
import io.github.tfar.tohoop.core.data.UpdateCrypto
import io.github.tfar.tohoop.core.data.UpdateInstaller
import io.github.tfar.tohoop.feature.onboarding.UrlOpener

/**
 * What the Swift app gives the shared code (ADR-0033). These parts need Apple frameworks
 * that only Swift can call (CryptoKit) or that belong to the app (AppKit, notifications).
 */
public interface ApplePlatform {
    /** The app version, for example "1.2.0". */
    public val appVersion: String

    /** Where data lives. Null: `~/Library/Application Support/Tohoop`, as in the JVM app. */
    public val dataDirectory: String?

    /**
     * Development runs only: keep credentials in a file in [dataDirectory], not in the keychain
     * (AGENTS.md §3). The Swift app sets it only in debug builds.
     */
    public val testCredentials: Boolean

    /** Ed25519 and SHA-256 for the update check (ADR-0014), with CryptoKit. */
    public val updateCrypto: UpdateCrypto

    public val urlOpener: UrlOpener

    /** The daily summary and the dock badge (ADR-0013, ADR-0025). */
    public val summaryNotifier: SummaryNotifier

    /** Personal reminders as notifications with Done and Snooze (ADR-0044). */
    public val reminderNotifier: ReminderNotifier

    /** Picture scaling for attachments (ADR-0029). */
    public val imageShrinker: ImageShrinker

    public val updateInstaller: UpdateInstaller
}
