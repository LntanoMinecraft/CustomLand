package com.lntano.customland.core.root

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Resolves the top foreground application package via persistent libsu shell so
 * notifications can expose an "Open Source App" quick action.
 */
object ForegroundAppResolver {

    private val RESUMED_ACTIVITY_REGEX =
        Regex("""(?:topResumedActivity|mResumedActivity|ResumedActivity).*?\s([a-zA-Z0-9_.]+)/[a-zA-Z0-9_.$]+""")

    private val IGNORED_PACKAGES = setOf(
        "com.lntano.customland",
        "com.android.systemui",
        "android"
    )

    suspend fun resolveForegroundPackage(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val result = RootSessionManager.exec(
                "dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity|ResumedActivity' | head -n 5"
            )
            if (!result.isSuccess) return@withContext null
            for (line in result.out) {
                val match = RESUMED_ACTIVITY_REGEX.find(line)
                val pkg = match?.groupValues?.getOrNull(1)
                if (!pkg.isNullOrBlank() && pkg !in IGNORED_PACKAGES) {
                    return@withContext pkg
                }
            }
            null
        }.getOrNull()
    }
}
