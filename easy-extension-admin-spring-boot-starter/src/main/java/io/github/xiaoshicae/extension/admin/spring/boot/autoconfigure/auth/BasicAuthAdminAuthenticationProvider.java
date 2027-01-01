package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import jakarta.servlet.http.HttpServletRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Ready-made {@link AdminAuthenticationProvider} that validates HTTP Basic
 * credentials against a configured username/password pair.
 * <p>
 * Intended as a "turn it on and go" option for small deployments. For anything
 * more sophisticated (session-based login, SSO, Spring Security chains, JWT
 * validation, etc.), implement {@link AdminAuthenticationProvider} directly or
 * stack another provider alongside this one — all providers have
 * to succeed.
 * </p>
 * <p>
 * Credentials are compared in constant time to avoid trivial timing side-channels.
 * Credentials are never logged.
 * </p>
 */
public class BasicAuthAdminAuthenticationProvider implements AdminAuthenticationProvider {

    private static final String SCHEME = "Basic ";

    private final byte[] expectedCredentials;
    private final String realm;

    public BasicAuthAdminAuthenticationProvider(String username, String password, String realm) {
        if (username == null || username.isEmpty()) {
            throw new IllegalArgumentException("username must not be empty");
        }
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("password must not be empty");
        }
        this.expectedCredentials = (username + ":" + password).getBytes(StandardCharsets.UTF_8);
        this.realm = realm == null || realm.isBlank() ? "Easy Extension Admin" : realm;
    }

    @Override
    public boolean authenticate(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            return false;
        }
        byte[] credentials;
        try {
            credentials = Base64.getDecoder().decode(header.substring(SCHEME.length()).trim());
        } catch (IllegalArgumentException malformed) {
            return false;
        }
        // as a whole: a username may contain a colon, and the response time must not tell which of the two is wrong
        return MessageDigest.isEqual(expectedCredentials, credentials);
    }

    @Override
    public String getChallenge() {
        String quoted = realm.replace("\\", "\\\\").replace("\"", "\\\"");
        // the bytes of UTF-8 as the characters of a header: Tomcat drops a header with any other character, and without
        // the header a browser does not ask for credentials
        return "Basic realm=\"" + new String(quoted.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1) + "\"";
    }
}
