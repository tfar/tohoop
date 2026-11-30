package io.github.tfar.tohoop.core.model

/** A license of a library, for example "Apache License 2.0". [url] may be empty. */
public data class LicenseInfo(
    val name: String,
    val url: String,
)

/** A library that the app ships, with its licenses (ADR-0026). */
public data class ThirdPartyLibrary(
    val group: String,
    val name: String,
    val version: String,
    val licenses: List<LicenseInfo>,
)

/** The libraries of this app build. Each app entry module provides a generated list (ADR-0026). */
public fun interface LicenseCatalog {
    public fun libraries(): List<ThirdPartyLibrary>
}
