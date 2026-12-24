package com.andrerinas.openheadunit.aap

import com.andrerinas.openheadunit.contract.HeadUnit
import com.andrerinas.openheadunit.contract.NavigationUpdateIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NavigationUpdatePermissionTest {

    @Test
    fun manifestDeclaresThePermissionUnderTheApplicationId() {
        val candidates = listOf(
            File("src/main/AndroidManifest.xml"),
            File("app/src/main/AndroidManifest.xml"),
        )
        val manifest = candidates.firstOrNull { it.isFile }
            ?: error("Could not locate AndroidManifest.xml from ${File(".").absolutePath}")
        val xml = manifest.readText()
        assertTrue(
            "AndroidManifest.xml must declare \${applicationId}.permission.NAVIGATION_UPDATE",
            xml.contains("""android:name="${'$'}{applicationId}.permission.NAVIGATION_UPDATE""""),
        )
    }

    @Test
    fun theReleasedApplicationIdSendsTheContractPermission() {
        assertEquals(NavigationUpdateIntent.BROADCAST_PERMISSION, NavigationUpdatePermission.of(HeadUnit.packageName))
    }

    @Test
    fun anotherApplicationIdSendsItsOwn() {
        assertEquals("com.example.fork.permission.NAVIGATION_UPDATE", NavigationUpdatePermission.of("com.example.fork"))
    }
}
