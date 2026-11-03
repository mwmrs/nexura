package de.mwmrs.nexura.core.media;

import de.mwmrs.nexura.core.config.NexuraConfig;
import de.mwmrs.nexura.core.media.UnusableFileException.Reason;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import org.jboss.logging.Logger;

/**
 * Runs the libvips CLI as a child process: input on stdin, output on stdout, so that no file of
 * the upload is written outside the app. Every call runs under {@code timeout -s KILL} and
 * {@code ulimit -v} with untrusted loaders (SVG, JPEG 2000, …) blocked; a crash or memory
 * exhaustion ends the child, never the app. The environment is set inside the script, so it
 * also applies through a launcher such as {@code docker exec}.
 */
final class Vips {

    private static final Logger LOG = Logger.getLogger(Vips.class);

    /**
     * Untrusted loaders off, one thread, never spill to disk (the address space limit is the only
     * bound), and first in line for the OOM killer, so that memory pressure ends vips, not the JVM.
     */
    private static final String PRELUDE = "set -o pipefail;"
            + " export VIPS_BLOCK_UNTRUSTED=1 VIPS_CONCURRENCY=1 VIPS_DISC_THRESHOLD=4g;"
            + " echo 1000 > /proc/self/oom_score_adj 2>/dev/null;"
            + " ulimit -v \"$1\" || exit 125; shift; ";
    private static final int MAX_STDERR = 4096;
    /** Extra time for process start and teardown on top of the kill timeout. */
    private static final long GRACE_MILLIS = 5000;

    record Result(int exitCode, byte[] stdout) {

        boolean ok() {
            return exitCode == 0;
        }
    }

    private final List<String> launcher;
    private final long memoryKib;
    private final long timeoutMillis;

    Vips(NexuraConfig.Media config) {
        this.launcher = config.vipsLauncher().orElse(List.of());
        this.memoryKib = config.memoryLimitMib() * 1024L;
        this.timeoutMillis = Math.max(1, config.timeout().toMillis());
    }

    /**
     * Runs {@code script} with {@code sh -c}; {@code $1}, {@code $2}, … are {@code args}. Output
     * beyond {@code maxOutput} bytes ends the call with {@link Reason#TOO_LARGE}.
     */
    Result run(String script, byte[] input, long maxOutput, String... args) {
        List<String> command = new ArrayList<>(launcher);
        String seconds = String.format(Locale.ROOT, "%.3f", timeoutMillis / 1000.0);
        command.addAll(List.of("timeout", "-s", "KILL", seconds, "sh", "-c", PRELUDE + script,
                "vips", Long.toString(memoryKib)));
        command.addAll(List.of(args));
        Process process;
        try {
            process = new ProcessBuilder(command).start();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot start vips", e);
        }
        try {
            Thread writer = Thread.ofVirtual().start(() -> feed(process.getOutputStream(), input));
            ByteArrayOutputStream errors = new ByteArrayOutputStream();
            Thread errorReader = Thread.ofVirtual().start(() -> keepHead(process.getErrorStream(), errors));
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            boolean complete = drain(process.getInputStream(), output, maxOutput);
            if (!complete) {
                process.destroyForcibly();
                throw new UnusableFileException(Reason.TOO_LARGE);
            }
            if (!process.waitFor(timeoutMillis + GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                throw new UnusableFileException(Reason.DAMAGED);
            }
            writer.join();
            errorReader.join();
            int exitCode = process.exitValue();
            if (exitCode != 0) {
                LOG.debugf("vips exited with %d: %s", exitCode, errors.toString());
            }
            return new Result(exitCode, output.toByteArray());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for vips", e);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    /** Writes the input; a child that stops reading early (rejected file) closes the pipe. */
    private static void feed(OutputStream stdin, byte[] input) {
        try (stdin) {
            stdin.write(input);
        } catch (IOException ignored) {
            // The exit code tells what happened.
        }
    }

    /** Keeps the first {@value #MAX_STDERR} bytes and discards the rest, so that the child never blocks. */
    private static void keepHead(InputStream stream, ByteArrayOutputStream target) {
        byte[] buffer = new byte[8192];
        try (stream) {
            int read;
            while ((read = stream.read(buffer)) != -1) {
                target.write(buffer, 0, Math.max(0, Math.min(read, MAX_STDERR - target.size())));
            }
        } catch (IOException ignored) {
            // Diagnostics only.
        }
    }

    /** Reads up to {@code limit} bytes; false if there was more. */
    private static boolean drain(InputStream stream, ByteArrayOutputStream target, long limit) {
        byte[] buffer = new byte[64 * 1024];
        try (stream) {
            int read;
            while ((read = stream.read(buffer)) != -1) {
                if (target.size() + read > limit) {
                    return false;
                }
                target.write(buffer, 0, read);
            }
            return true;
        } catch (IOException e) {
            return true;
        }
    }
}
