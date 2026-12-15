package net.vanillaplus.vpguard.update;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;

/** Abstraction over HTTP so the update logic can be tested without a network. */
public interface HttpFetcher {
    /**
     * Streams the response body of a GET request into {@code sink}.
     *
     * @throws IOException on network errors, non-200 status, or when more than {@code maxBytes} would be written
     */
    void fetch(URI uri, long maxBytes, OutputStream sink) throws IOException;
}
