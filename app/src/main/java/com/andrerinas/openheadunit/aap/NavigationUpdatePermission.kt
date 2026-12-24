package com.andrerinas.openheadunit.aap

import com.andrerinas.openheadunit.contract.NavigationUpdateIntent

/**
 * The permission that guards the NAVIGATION_UPDATE broadcast: the one the manifest declares as
 * `${applicationId}.permission.NAVIGATION_UPDATE`. For this app's own application id it is
 * [NavigationUpdateIntent.BROADCAST_PERMISSION]; a build under another id declares and sends its
 * own, so it can be installed beside this one.
 */
object NavigationUpdatePermission {
    fun of(packageName: String?): String =
        if (packageName.isNullOrBlank()) NavigationUpdateIntent.BROADCAST_PERMISSION
        else "$packageName.permission.NAVIGATION_UPDATE"
}
