package ru.yourok.torrserve.server.local

import android.content.Context
import android.os.Build
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/**
 * Downloads ffprobe for Android.
 *
 * The old client (UpdaterServer.downloadFFProbe) used static builds from
 * ffbinaries-prebuilt v4.4.1 — they run on Android, but Silo requires ffmpeg >= 6.0,
 * so it rejects 4.4.1. Here we use the same source (johnvansickle static builds)
 * but a newer one: ffmpeg-static b6.1.1 (contains ffprobe 7.0.2-static) in gzip.
 * The server looks for `ffprobe` next to itself (filesDir), the name is fixed: ffprobe.
 */
object FfprobeDownloader {

    const val NAME = "ffprobe"

    /** Static builds for Linux ARM/ARM64/x86 (contains ffprobe 7.0.2-static). */
    private const val BASE = "https://github.com/eugeneware/ffmpeg-static/releases/download/b6.1.1"

    fun archSuffix(): String {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "armeabi-v7a"
        return when (abi) {
            "arm64-v8a" -> "arm64"
            "armeabi-v7a", "armeabi" -> "arm7"
            "x86_64" -> "amd64"
            "x86" -> "386"
            else -> "arm7"
        }
    }

    fun url(): String = when (archSuffix()) {
        "arm7" -> "$BASE/ffprobe-linux-arm.gz"
        "arm64" -> "$BASE/ffprobe-linux-arm64.gz"
        "386" -> "$BASE/ffprobe-linux-ia32.gz"
        else -> "$BASE/ffprobe-linux-x64.gz"
    }

    fun file(context: Context): File = File(context.filesDir, NAME)

    fun isInstalled(context: Context): Boolean = file(context).exists()

    /** Version line of the installed ffprobe, or null if it does not run. */
    fun version(context: Context): String? = run(file(context), "-version")
        ?.lineSequence()?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    /**
     * First output line, or null if the binary failed to start.
     *
     * NOTE: `Process.waitFor(long, TimeUnit)` is only available since API 26.
     * On older Android versions (e.g. 7.1.2 / API 25) calling it directly
     * throws NoSuchMethodError, so we fall back to waiting in a separate thread
     * with a manual timeout.
     */
    fun run(binary: File, vararg args: String): String? = try {
        val process = ProcessBuilder(listOf(binary.absolutePath) + args)
            .redirectErrorStream(true)
            .start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        waitForWithTimeout(process, 10, TimeUnit.SECONDS)
        output.takeIf { output.isNotEmpty() }
    } catch (e: Exception) {
        null
    }

    /**
     * Waits for [process] to finish, but no longer than [timeout].
     * Uses [Process.waitFor] on API 26+, and a helper thread with [CountDownLatch]
     * on older versions where `waitFor(long, TimeUnit)` does not exist.
     */
    private fun waitForWithTimeout(process: Process, timeout: Long, unit: TimeUnit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (!process.waitFor(timeout, unit)) {
                process.destroyForcibly()
            }
            return
        }

        val latch = CountDownLatch(1)
        val waiter = Thread {
            try {
                process.waitFor()
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                latch.countDown()
            }
        }
        waiter.isDaemon = true
        waiter.start()
        if (!latch.await(timeout, unit)) {
            process.destroyForcibly()
        }
    }

    /**
     * Downloads the gzip with ffprobe, unpacks the binary into filesDir, sets
     * the executable permission and verifies it by running it.
     * [onProgress] receives percentages 0..100.
     */
    fun download(context: Context, onProgress: (Int) -> Unit = {}) {
        val target = file(context)
        val zip = File(context.cacheDir, "ffprobe.gz")
        try {
            val conn = (URL(url()).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 60000
                instanceFollowRedirects = true
            }
            try {
                if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                var done = 0L
                conn.inputStream.use { input ->
                    FileOutputStream(zip).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                            done += n
                            if (total > 0) onProgress((done * 100 / total).toInt())
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (target.exists()) target.delete()
            GZIPInputStream(zip.inputStream().buffered()).use { gz ->
                FileOutputStream(target).use { out -> gz.copyTo(out) }
            }
            if (!target.setExecutable(true, true)) throw IllegalStateException("cannot set exec permission")
            onProgress(100)

            if (version(context) == null) throw IllegalStateException("ffprobe does not run on this device")
        } catch (e: Exception) {
            target.delete()
            throw e
        } finally {
            if (zip.exists()) zip.delete()
        }
    }
}
