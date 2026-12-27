package `in`.abhijithvijayan.opendash.auto

import com.andrerinas.openheadunit.main.settings.SettingItem

/**
 * Which rows of upstream's settings list a rider sees on a scooter. Everything else (USB, Self
 * Mode, car launcher, car identity, wheel keys, themes, other head units' hardware, automation)
 * is left out of both tabs and of search; the code behind it stays, held to the scooter's values
 * by [ScooterScope] and Settings. A row upstream adds later stays hidden until it is listed here.
 */
object ScooterSettings {

    /** The one short page: Connect with, Phones, Size, Sound, Send a report, Reset, Version and licences. */
    val BASIC: Set<String> = setOf(
        "permissions",
        "wifiConnectionMode", "nativePhones",
        "dpiPixelDensity",
        "enableAudioSink", "mapsAudioOnly",
        "resetSettings",
        "exportLogs",
        "version", "about",
    )

    /** Behind Advanced: support and tuning for when something does not work. */
    val ADVANCED: Set<String> = setOf(
        // Connection
        "bluetoothAddress", "galCompatibilityMode", "showToastMessages",
        "nativeOnlyListedPhones", "nativeAaWakeRemeasure",
        "nativeApTransport", "useSystemHotspot", "autoEnableHotspot", "hotspotBand", "fiveGhzChannel",
        "projectionSetupQr", "wifiDirectBand", "wifiDirectLastNetwork", "wifiDirectGroupIdentity",
        // Picture
        "viewMode", "videoCodec", "fpsLimit", "narrowBandProfileCap", "debugVideoLowLatency",
        // Sound
        "staticAudioFocus", "playbackFocusMode", "playbackFocusModeStaticHint", "audioStreamSettings",
        "useAAudioOutput", "useAacAudio", "audioVolumeOffsets", "audioMatchingMode", "audioMatchingModeHint",
        "audioLatencyMultiplier", "audioQueueCapacity", "speedVolumeMode", "syncMediaSessionAaMetadata",
        "autoResumePlaybackOnReconnect",
        // Calls
        "raiseProjectionDuringCall", "keepCallsOnPhone",
        // Support
        "exportSettings", "importSettings", "performanceOverlay", "logLevel", "logSource", "logLocation", "captureLog",
    )

    /** Section headers and the bottom Save action pass; a header with no rows left is dropped later. */
    fun visible(items: List<SettingItem>): List<SettingItem> = items.filter { item ->
        when (item) {
            is SettingItem.CategoryHeader, is SettingItem.SubHeader -> true
            is SettingItem.ScopeNotice -> false
            is SettingItem.ActionButton -> item.stableId == "bottomSaveButton"
            else -> item.stableId in BASIC || item.stableId in ADVANCED
        }
    }
}
