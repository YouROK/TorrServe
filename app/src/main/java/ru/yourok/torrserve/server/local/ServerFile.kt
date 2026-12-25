package ru.yourok.torrserve.server.local

import android.util.Log
import com.topjohnwu.superuser.Shell
import ru.yourok.torrserve.BuildConfig
import ru.yourok.torrserve.app.App
import ru.yourok.torrserve.settings.Settings
import ru.yourok.torrserve.settings.Settings.useLocalAuth
import java.io.ByteArrayInputStream
import java.io.File

class ServerFile : File(App.context.filesDir, "torrserver") {
    private val TAG = "ServerFile"
    private val lock = Any()

    // LAZY: these touch StorageManager (Binder IPC via getExternalFilesDir)
    // and must NOT run on the main thread during Service instantiation.
    private val setspath: String by lazy { Settings.getTorrPath() }
    private val logfpath: String by lazy { Settings.logPath() }
    private val logfile: String by lazy {
        if (logfpath.isNotEmpty()) File(logfpath, "torrserver.log").path else "/dev/null"
    }
    private val accsFile: File by lazy { File(setspath, "accs.db") }

    fun run(auth: String = Settings.getServerAuth()) {
        if (!exists())
            return
        synchronized(lock) {
            // The old shellJob guard was per-instance and could get out of sync
            // when stop() was called on a different ServerFile instance than run().
            // Check the actual process instead, so any instance can run() safely.
            if (isRunning()) {
                if (BuildConfig.DEBUG) Log.d(TAG, "run(): already running, skip")
                return
            }

            val argsArr = mutableListOf<String>()
            if (useLocalAuth() && auth.isNotBlank() && storeAccs(auth))
                argsArr.add("--httpauth")
            if (Settings.isWebDAVStart())
                argsArr.add("--webdav")
            val args = argsArr.joinToString(" ")

            Shell.enableVerboseLogging = BuildConfig.DEBUG
            if (BuildConfig.DEBUG) Log.d(TAG, "CMD: $path -k --path $setspath --logpath $logfile $args 1>>$logfile 2>&1 &")
            val shell = if (Settings.isRootStart())
                Shell.Builder.create().build()
            else
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_NON_ROOT_SHELL)
                    .build()
            shell.newJob()
                .add("export GODEBUG=madvdontneed=1")
                .add("$path -k --path $setspath --logpath $logfile $args 1>>$logfile 2>&1 &")
                .exec()
        }
    }

    fun stop() {
        if (!exists())
            return
        synchronized(lock) {
            Shell.enableVerboseLogging = BuildConfig.DEBUG
            // killall matches the kernel comm name, which is truncated to 15 chars.
            val procName = this.name.take(15)
            var killed = false
            if (Shell.rootAccess()) {
                try {
                    Shell.su("killall -9 $procName").exec()
                    killed = true
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) Log.w(TAG, "su kill failed: ${e.message}")
                }
            }
            // do nothing with -k startup switch?
            if (!killed) {
                try {
                    Shell.sh("killall -9 $procName").exec()
                } catch (e: Exception) {
                    if (BuildConfig.DEBUG) Log.w(TAG, "sh kill failed: ${e.message}")
                }
            }
        }
    }

    fun isRunning(): Boolean {
        if (!exists()) return false
        val procName = this.name

        // 1. /proc scan — kernel interface, present on every Android.
        val dirs = File("/proc").listFiles { f -> f.isDirectory && f.name.all(Char::isDigit) }
        if (dirs != null) {
            for (dir in dirs) {
                try {
                    if (File(dir, "comm").readText().trim() == procName) return true
                } catch (_: Exception) {
                    // process vanished between listing and read, or unreadable — skip
                }
            }
            // A negative /proc result is trustworthy only if /proc isn't filtered
            // for our UID, and we're not looking for a root-owned process we may
            // not be able to see. Otherwise fall back to the shell.
            if (canSeeOtherUids() && !Settings.isRootStart()) return false
        }
        // 2. Filtered /proc, enumeration failed, or root-started server — shell fallback.
        return isRunningViaShell(procName)
    }

    private fun canSeeOtherUids(): Boolean =
        try {
            File("/proc/1/comm").canRead()
        } catch (_: Exception) {
            false
        }

    private fun isRunningViaShell(procName: String): Boolean {
        val truncated = procName.take(15)

        // pidof: exit 0 + output => found; exit 1 => not found; exit 127 => command missing.
        try {
            val r = Shell.sh("pidof $truncated").exec()
            if (r.isSuccess && r.out.any { it.isNotBlank() }) return true
            if (r.code == 1) return false
        } catch (_: Exception) {
        }

        // ps + grep (exclude the grep process itself). grep exit 1 => not found.
        for (cmd in listOf(
            "ps -A | grep -w $truncated | grep -v grep",
            "ps | grep -w $truncated | grep -v grep"
        )) {
            try {
                val r = Shell.sh(cmd).exec()
                if (r.isSuccess && r.out.any { it.isNotBlank() }) return true
                if (r.code == 1) return false
            } catch (_: Exception) {
            }
        }

        // Last resort for root-started servers: ask root. If su is unavailable
        // (stub, prompt, permission) we can't tell — err toward "running" so the
        // stop path still attempts the kill.
        if (Settings.isRootStart()) {
            try {
                val r = Shell.su("pidof $truncated").exec()
                if (r.isSuccess && r.out.any { it.isNotBlank() }) return true
                if (r.code == 1) return false
            } catch (_: Exception) {
            }
        }

        // Could not determine liveness — err toward "running".
        return true
    }

    private fun storeAccs(auth: String): Boolean {
        if (auth.isNotBlank() && auth.split(":").size == 2) {
            if (BuildConfig.DEBUG) Log.d(TAG, "storeAccs() got auth \"$auth\"")
            try {
                // remove stale auth
                if (accsFile.exists() && accsFile.canWrite()) {
                    if (BuildConfig.DEBUG) Log.d(TAG, "storeAccs() delete $accsFile")
                    accsFile.delete()
                }
                // create new accs.db
                val user = auth.split(":")[0].trim()
                val pass = auth.split(":")[1].trim()
                if (BuildConfig.DEBUG) Log.d(TAG, "storeAccs() save auth \"$user:$pass\" to $accsFile")
                val content = "{\"$user\":\"$pass\"}"
                val inputStream = ByteArrayInputStream(content.toByteArray())
                if (accsFile.createNewFile())
                    inputStream.use { input ->
                        accsFile.outputStream().use { output ->
                            input.copyTo(output)
                            output.flush()
                            output.close()
                        }
                    }
            } catch (_: Exception) {
                return false
            }
            return true
        }
        return false
    }
}