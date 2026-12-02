package com.lntano.customland.core.root

import com.lntano.customland.BuildConfig
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Manages a single persistent libsu root shell session.
 */
object RootSessionManager {

    private val initialized = AtomicBoolean(false)

    fun init() {
        if (initialized.compareAndSet(false, true)) {
            Shell.enableVerboseLogging = BuildConfig.DEBUG
            Shell.setDefaultBuilder(
                Shell.Builder.create()
                    .setFlags(Shell.FLAG_MOUNT_MASTER)
                    .setTimeout(10)
            )
        }
    }

    suspend fun probeRoot(): Boolean = withContext(Dispatchers.IO) {
        init()
        runCatching {
            val shell = Shell.getShell()
            if (shell.isRoot) {
                val idResult = Shell.cmd("id").exec()
                idResult.isSuccess && idResult.out.any { it.contains("uid=0") }
            } else {
                false
            }
        }.getOrDefault(false)
    }

    suspend fun exec(vararg commands: String): Shell.Result = withContext(Dispatchers.IO) {
        init()
        Shell.cmd(*commands).exec()
    }
}
