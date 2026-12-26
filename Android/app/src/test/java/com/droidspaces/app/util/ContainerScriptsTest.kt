package com.droidspaces.app.util

import android.util.Log
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContainerScriptsTest {
    private val lines = mutableListOf<Pair<Int, String>>()
    private val output = ScriptOutput { level, message -> lines.add(level to message) }

    @Test
    fun theReasonIsKeptOutOfTheLog() {
        var stopped = false
        output.onStopped = { stopped = true }
        listOf(
            "[JOB] RESIZE\tUbuntu 24.04\tUbuntu\t", "[PID] 123", "Stopping the container...", "[STOPPED]",
            "[ERROR] resize2fs: New size smaller than minimum (2718432)", "[FAILED] 8 GB is too small. Pick a larger size.", "[EXIT] 1"
        ).forEach(output::line)

        assertEquals("8 GB is too small. Pick a larger size.", output.reason)
        assertEquals(1, output.exitCode)
        assertFalse(output.succeeded)
        assertTrue(stopped)
        assertEquals(
            listOf(Log.INFO to "Stopping the container...", Log.ERROR to "resize2fs: New size smaller than minimum (2718432)"),
            lines
        )
    }

    @Test
    fun aScriptThatNeverSaidItEndedDidNotWork() {
        output.line("[SPARSE] Copying the rootfs (this may take a while)...")
        assertNull(output.exitCode)
        assertFalse(output.succeeded)
    }

    @Test
    fun theLevelIsWhatTheWriterSaidAndNotWhatTheWordsSay() {
        assertEquals(Log.INFO, logLine("Pass 5: Checking group summary information, 0 errors, nothing failed").first)
        assertEquals(Log.INFO, logLine("[SPARSE] Verifying filesystem integrity (e2fsck)...").first)
        assertEquals(Log.WARN to "No timezone", logLine("[WARN] No timezone"))
        // The backend's own marks, coloured
        assertEquals(Log.ERROR, logLine("[\u001B[1;31m-\u001B[0m] Container 'a' is not running or invalid.").first)
        assertEquals(Log.WARN, logLine("[\u001B[1;33m!\u001B[0m] Found stale mount").first)
        assertEquals(Log.INFO, logLine("[\u001B[1;32m+\u001B[0m] Container started").first)
    }

    @Test
    fun aHostileNameStaysOneArgument() {
        val command = ContainerScripts.command("/s/x.sh", listOf("a'; reboot; '", "/a b/c"), null, "bb")
        assertTrue(command, command.contains("""setsid sh '/s/x.sh' 'a'\''; reboot; '\''' '/a b/c' 2>&1"""))
    }

    @Test
    fun aDistroIsFoundInAFileNameOnlyAsAWord() {
        mapOf(
            "fedora-44-dev.tar.xz" to "Fedora", "archlinux-2026.tar.gz" to "Arch", "ArchLinuxARM-aarch64-latest.tar.gz" to "Arch",
            "alpine-minirootfs-3.22.8-x86_64.tar.gz" to "Alpine", "ubuntu-base-24.04.5-base-amd64.tar.gz" to "Ubuntu",
            "openSUSE-Tumbleweed.tar.xz" to "openSUSE", "linuxmint_22.tar.gz" to "Mint", "debian13.tar.xz" to "Debian",
            "backup-2026.tar.gz" to null, "restored-aarch64.tar.gz" to null, "avoided.tar.gz" to null
        ).forEach { (name, distro) -> assertEquals(name, distro, IconUtils.distroInFileName(name)) }
    }

    @Test
    fun aFileFromARepositoryIsKnownByItsName() {
        val asset = RootfsAsset("Raspberry Pi OS", "", "aarch64", "https://x.org/a.tar.xz", 1, "20261220", "someone", "x")
        assertTrue(RootfsAsset.isFileName(asset.uniqueFilename))
        assertTrue(RootfsAsset.isFileName(asset.uniqueFilename.replace(".tar.xz", " (1).tar.xz")))
        assertTrue(RootfsAsset.isFileName(asset.uniqueFilename.replace(".tar.xz", ".tar (1).xz")))
        assertFalse(RootfsAsset.isFileName("ubuntu-base-24.04.5-base-amd64.tar.gz"))
    }
}
