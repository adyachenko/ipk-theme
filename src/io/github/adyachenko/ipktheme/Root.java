package io.github.adyachenko.ipktheme;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;

/** One shell command as root through su. Blocks: call it off the main thread. */
final class Root {
    /** su is missing or refused to start. */
    static final int NO_SU = -1;
    /** The command did not finish in time and was killed. */
    static final int TIMED_OUT = -2;

    static final class Result {
        final int exit;
        /** stdout and stderr together. */
        final String out;

        Result(int exit, String out) {
            this.exit = exit;
            this.out = out;
        }
    }

    private Root() {
    }

    static Result run(String command, long timeoutSec) {
        Process p;
        try {
            p = new ProcessBuilder("su", "-c", command).redirectErrorStream(true).start();
        } catch (IOException e) {
            return new Result(NO_SU, "нет su: " + e.getMessage());
        }
        try {
            p.getOutputStream().close();
            // su prints little; reading it all before waitFor cannot block on a full pipe for long.
            String out = read(p.getInputStream());
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                p.destroyForcibly();
                return new Result(TIMED_OUT, out);
            }
            return new Result(p.exitValue(), out);
        } catch (IOException e) {
            p.destroyForcibly();
            return new Result(NO_SU, e.getMessage());
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            return new Result(TIMED_OUT, "прервано");
        }
    }

    static String read(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[4096];
        int n;
        while ((n = in.read(chunk)) > 0) {
            buf.write(chunk, 0, n);
        }
        return buf.toString("UTF-8");
    }
}
