package orbis.launcher;

import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.concurrent.CancellationException;

/** Tries a network request again when the failure looks temporary (timeouts, no route yet, a dropped connection). */
final class Retry {
    private Retry() { }

    interface Action<T> { T run() throws IOException; }

    static boolean temporary(IOException failure) {
        return failure instanceof SocketTimeoutException || failure instanceof ConnectException
                || failure instanceof UnknownHostException || failure instanceof NoRouteToHostException
                || failure instanceof SocketException;
    }

    /** Runs the action up to {@code attempts} times, waiting 1x, 3x, 9x... {@code baseDelayMillis} between tries. */
    static <T> T run(int attempts, long baseDelayMillis, Action<T> action) throws IOException {
        long delay = baseDelayMillis;
        for (int attempt = 1; ; attempt++) {
            try {
                return action.run();
            } catch (IOException failure) {
                if (attempt >= attempts || !temporary(failure)) throw failure;
                System.out.println("launcher: network request failed (" + failure.getMessage() + "), trying again ("
                        + (attempt + 1) + "/" + attempts + ")");
                try { Thread.sleep(delay); }
                catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new CancellationException("Download cancelled");
                }
                delay *= 3;
            }
        }
    }
}
