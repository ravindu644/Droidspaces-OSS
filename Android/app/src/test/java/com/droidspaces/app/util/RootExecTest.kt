package com.droidspaces.app.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList

// The host's sh stands in for su; the process handling is the same
class RootExecTest {
    // The kill finds a process's children with pgrep -P, which every phone has in toybox. A
    // build machine without procps gets this stand-in, last in PATH so a real pgrep wins
    private val path = Files.createTempDirectory("pgrep").toFile().let { dir ->
        dir.deleteOnExit()
        File(dir, "pgrep").apply {
            deleteOnExit()
            writeText(
                """
                #!/bin/sh
                parent=${'$'}2
                for d in /proc/[0-9]*; do
                    { read -r stat < ${'$'}d/stat; } 2>/dev/null || continue
                    set -- ${'$'}{stat##*) }
                    [ "${'$'}2" = "${'$'}parent" ] && echo ${'$'}{d#/proc/}
                done
                """.trimIndent()
            )
            setExecutable(true)
        }
        System.getenv("PATH").orEmpty() + File.pathSeparator + dir
    }

    private val root = RootExec { ProcessBuilder("sh", "-c", it).apply { environment()["PATH"] = path }.start() }

    private fun since(start: Long) = (System.nanoTime() - start) / 1_000_000

    // The pids whose command line holds [marker], as pgrep -f finds them
    private fun pids(marker: String) = File("/proc").listFiles { f -> f.name.all(Char::isDigit) }.orEmpty()
        .filter { runCatching { File(it, "cmdline").readText().contains(marker) }.getOrDefault(false) }
        .map { it.name }

    private fun running(marker: String) = pids(marker).isNotEmpty()

    @Test
    fun hungChangeBlocksNeitherReadsNorTheLaneForLong() = runBlocking<Unit> {
        val start = System.nanoTime()
        val hung = async(Dispatchers.Default) { root.change("sleep 30", timeoutMs = 2_000) }
        delay(300)

        val read = root.read("echo read")
        assertEquals(listOf("read"), read.out)
        assertTrue("the read waited for the hung change: ${since(start)}ms", since(start) < 1_500)

        // Queued behind the hung change, it runs once the timeout kills that and frees the lane
        val next = root.change("echo next")
        assertTrue(hung.await().timedOut)
        assertEquals(listOf("next"), next.out)
        assertTrue("the lane stayed stuck: ${since(start)}ms", since(start) < 5_000)
    }

    @Test
    fun hungReadBlocksNeitherAReadNorAChange() = runBlocking<Unit> {
        val start = System.nanoTime()
        val hung = async(Dispatchers.Default) { root.read("sleep 30", timeoutMs = 2_000) }
        delay(300)

        assertEquals(listOf("read"), root.read("echo read").out)
        assertEquals(listOf("change"), root.change("echo change").out)
        assertTrue("something waited for the hung read: ${since(start)}ms", since(start) < 1_500)
        assertTrue(hung.await().timedOut)
    }

    @Test
    fun timeoutKillsTheWholeTree() = runBlocking<Unit> {
        val marker = "ds-tree-${System.nanoTime()}"
        val r = root.change("sh -c 'sleep 30; echo $marker' & wait", timeoutMs = 500)
        assertTrue(r.timedOut)
        assertTrue("a grandchild survived the timeout", !running(marker))
    }

    @Test
    fun cancelKillsTheWholeTree() = runBlocking<Unit> {
        val marker = "ds-cancel-${System.nanoTime()}"
        runCatching { withTimeout(500) { root.read("sh -c 'sleep 30; echo $marker' & wait") } }
        assertTrue("a grandchild survived the cancel", !running(marker))
    }

    // A screen that leaves must not cut a start or an extraction in half
    @Test
    fun aCancelledChangeRunsToItsEnd() = runBlocking<Unit> {
        val done = File.createTempFile("change", null).apply { delete() }
        val change = launch(Dispatchers.Default) { root.change("sleep 1; touch $done") }
        delay(300)
        change.cancelAndJoin()
        assertTrue("the cancel killed the change", done.delete())
    }

    // A change still waiting for its turn when its caller goes away is not dropped either
    @Test
    fun aChangeCancelledInTheQueueStillRuns() = runBlocking<Unit> {
        val done = File.createTempFile("queued", null).apply { delete() }
        val first = launch(Dispatchers.Default) { root.change("sleep 1") }
        delay(300)
        val queued = launch(Dispatchers.Default) { root.change("touch $done") }
        delay(200)
        queued.cancelAndJoin()
        first.join()
        assertTrue("the cancel dropped the queued change", done.delete())
    }

    // Each container has a lane of its own, so starting several takes as long as the slowest one
    @Test
    fun containersChangeSideBySide() = runBlocking<Unit> {
        val start = System.nanoTime()
        val seen = List(5) { CopyOnWriteArrayList<String>() }
        val runs = List(5) { i ->
            async(Dispatchers.Default) {
                root.change("echo $i start; sleep 1; echo $i end; exit $i", container = "c$i", onLine = { seen[i] += it })
            }
        }.map { it.await() }
        assertTrue("one waited for another: ${since(start)}ms", since(start) < 3_000)
        runs.forEachIndexed { i, r ->
            assertEquals(RootResult(i, listOf("$i start", "$i end"), emptyList()), r)
            assertEquals(r.out, seen[i])
        }
    }

    // A command stuck on one container, or on the host, costs the others nothing
    @Test
    fun aHungContainerHoldsUpNoOther() = runBlocking<Unit> {
        val start = System.nanoTime()
        val hung = listOf("stuck", "").map { async(Dispatchers.Default) { root.change("sleep 30", 3_000, it) } }
        delay(300)
        assertEquals(listOf("fine"), root.change("echo fine", container = "other").out)
        assertTrue("it waited for a hung one: ${since(start)}ms", since(start) < 1_500)
        hung.forEach { assertTrue(it.await().timedOut) }
    }

    // On one container the second change still waits for the first
    @Test
    fun oneContainerChangesInOrder() = runBlocking<Unit> {
        val log = File.createTempFile("order", null).apply { deleteOnExit() }
        val first = async(Dispatchers.Default) { root.change("echo 1 >> $log; sleep 1; echo 2 >> $log", container = "c") }
        delay(300)
        root.change("echo 3 >> $log", container = "c")
        first.await()
        assertEquals(listOf("1", "2", "3"), log.readLines())
    }

    @Test
    fun outputErrorsAndExitCode() = runBlocking<Unit> {
        val r = root.read("echo a; echo b >&2; echo c; exit 3")
        assertEquals(RootResult(3, listOf("a", "c"), listOf("b")), r)
    }

    // A timed out command keeps what it printed, which is where it stalled
    @Test
    fun timeoutKeepsTheOutputSoFar() = runBlocking<Unit> {
        val r = root.read("echo before; sleep 30", timeoutMs = 500)
        assertEquals(RootResult(TIMED_OUT, listOf("before"), emptyList()), r)
    }

    @Test
    fun aForkedDaemonHoldingThePipesDoesNotHangTheCall() = runBlocking<Unit> {
        val marker = "ds-daemon-${System.nanoTime()}"
        val start = System.nanoTime()
        val r = root.change("(sleep 5; echo $marker) & echo started")
        assertEquals(RootResult(0, listOf("started"), emptyList()), r)
        assertTrue("waited for the daemon: ${since(start)}ms", since(start) < 3_000)
        pids(marker).forEach { ProcessBuilder("sh", "-c", "kill $it").start().waitFor() }
    }

    @Test
    fun linesArriveWhileTheCommandRuns() = runBlocking<Unit> {
        val seen = CopyOnWriteArrayList<Pair<String, Long>>()
        val start = System.nanoTime()
        val r = root.change("echo first; sleep 1; echo second; printf last", onLine = { seen += it to since(start) })
        assertEquals(listOf("first", "second", "last"), seen.map { it.first })
        assertEquals(seen.map { it.first }, r.out)
        assertTrue("the first line waited for the command to end: ${seen[0].second}ms", seen[0].second < 800)
    }

    @Test
    fun noSuIsAFailureNotACrash() = runBlocking<Unit> {
        val r = RootExec { ProcessBuilder("/nonexistent/su", "-c", it).start() }.read("id")
        assertEquals(NO_ROOT, r.code)
        assertTrue(r.err.isNotEmpty())
    }
}
