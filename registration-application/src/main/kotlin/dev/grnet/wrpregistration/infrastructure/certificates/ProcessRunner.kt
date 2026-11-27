package dev.grnet.wrpregistration.infrastructure.certificates

import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.TimeUnit

fun interface ProcessRunner {
    /** Runs a bounded external process in the supplied working directory. */
    fun run(
        command: List<String>,
        workingDirectory: Path,
        timeout: Duration,
    ): ProcessResult
}

data class ProcessResult(
    val exitCode: Int,
    val stdout: ByteArray,
    val stderr: ByteArray,
)

// TODO: Later if more processrunners need to be moved -> put this code to infrastructure layer
class DefaultProcessRunner : ProcessRunner {
    /** Starts the process, enforces the timeout, and captures both output streams. */
    override fun run(
        command: List<String>,
        workingDirectory: Path,
        timeout: Duration,
    ): ProcessResult {
        val process =
            ProcessBuilder(command)
                .directory(workingDirectory.toFile())
                .redirectErrorStream(false)
                .start()

        if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
            process.destroyForcibly()
            throw IllegalStateException("OpenSSL process timed out")
        }

        return ProcessResult(
            exitCode = process.exitValue(),
            stdout = process.inputStream.readAllBytes(),
            stderr = process.errorStream.readAllBytes(),
        )
    }
}
