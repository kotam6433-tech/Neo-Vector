package org.matrix.vector.manager.data.repository

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The package exclusion list, as the zygisk module reads it.
 *
 * Excluded packages receive zero Vector injection: the check runs at the very top of
 * preAppSpecialize, before the daemon rendezvous whose traces some apps detect and terminate
 * themselves over. The list lives in `exclude.txt` inside the module directory
 * (`/data/adb/modules/zygisk_vector/exclude.txt`), one package per line, `#` comments and blank
 * lines ignored — the same file the native side parses, so what is written here is exactly what
 * takes effect after a reboot.
 *
 * The daemon has no interface for this file, so root shell is the way in, as it already is for
 * exporting logs (see TroubleshootScreen). A refusal is an expected outcome — parasitically the
 * manager is `com.android.shell`, which root managers usually trust; installed, it has its own
 * uid and must be allowed — so failures come back as [Result] for the screen to report as an
 * instruction rather than an error.
 */
object ExclusionRepository {

    const val EXCLUDE_FILE = "/data/adb/modules/zygisk_vector/exclude.txt"

    /**
     * Packages excluded in native code regardless of the file. Mirrored here only so the screen
     * can show them as always-on; removing them from the file changes nothing.
     */
    val ALWAYS_EXCLUDED: List<String> = listOf("com.supercell.brawlstars")

    private val PACKAGE_PATTERN =
        Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isValidPackageName(name: String): Boolean = PACKAGE_PATTERN.matches(name.trim())

    /** The packages in the file, in file order, comments and blanks dropped. */
    suspend fun read(): Result<List<String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                // A missing file is an empty list, not a failure: the module ships one, but a
                // reader who deleted it has said the same thing an empty file says.
                val output = runRoot("cat $EXCLUDE_FILE 2>/dev/null || true")
                parse(output)
            }
        }

    /**
     * Rewrites the file with [packages], preserving the header comment the shipped file carries
     * so the file still explains itself to anyone who opens it by hand.
     */
    suspend fun write(packages: List<String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildString {
                    appendLine("# Packages listed here (one per line) receive zero Vector injection.")
                    appendLine("# Matching is against the package part of the process name, so an entry")
                    appendLine("# also covers that app's \":remote\" style subprocesses.")
                    appendLine("# com.supercell.brawlstars is always excluded, even if removed from here.")
                    packages.distinct().forEach { appendLine(it) }
                }
                // Package names are validated before they reach here, and the heredoc delimiter
                // is quoted, so nothing in the body is expanded by the shell.
                runRoot(
                    "mkdir -p ${EXCLUDE_FILE.substringBeforeLast('/')} && " +
                        "cat > $EXCLUDE_FILE <<'VECTOR_EXCLUDE_EOF'\n" +
                        body +
                        "VECTOR_EXCLUDE_EOF\n" +
                        "chmod 644 $EXCLUDE_FILE"
                )
                Unit
            }
        }

    internal fun parse(contents: String): List<String> =
        contents
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .distinct()
            .toList()

    private fun runRoot(command: String): String {
        val process =
            ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().use { it.readText() }
        if (process.waitFor() != 0) throw RootRefused(output.trim())
        return output
    }

    /** Root said no, or there is none. Carries whatever `su` had to say, which is often nothing. */
    class RootRefused(output: String) : Exception(output)
}
