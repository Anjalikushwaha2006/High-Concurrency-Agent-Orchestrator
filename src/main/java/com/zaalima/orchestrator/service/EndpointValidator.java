package com.zaalima.orchestrator.service;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;
import java.util.Set;

/** An agent endpoint must be a URL like http://host:7001 (http, https, grpc or grpcs, with a host). */
public final class EndpointValidator {

    private static final Set<String> ALLOWED_SCHEMES = Set.of("http", "https", "grpc", "grpcs");
    private static final int MAX_LENGTH = 2048;

    private EndpointValidator() {
    }

    public static boolean isValid(String endpoint) {
        if (endpoint == null || endpoint.isBlank() || endpoint.length() > MAX_LENGTH) {
            return false;
        }
        try {
            URI uri = new URI(endpoint.trim());
            String scheme = uri.getScheme();
            return scheme != null
                    && ALLOWED_SCHEMES.contains(scheme.toLowerCase(Locale.ROOT))
                    && uri.getHost() != null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
