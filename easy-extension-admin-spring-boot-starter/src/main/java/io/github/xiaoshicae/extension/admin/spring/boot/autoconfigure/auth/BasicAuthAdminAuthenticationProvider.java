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

    private final byte[] expectedUsernameBytes;
    private final byte[] expectedPasswordBytes;
    private final String realm;

    public BasicAuthAdminAuthenticationProvider(String username, String password, String realm) {
        if (username == null || username.isEmpty()) {
            throw new IllegalArgumentException("username must not be empty");
        }
        if (password == null || password.isEmpty()) {
            throw new IllegalArgumentException("password must not be empty");
        }
        this.expectedUsernameBytes = username.getBytes(StandardCharsets.UTF_8);
        this.expectedPasswordBytes = password.getBytes(StandardCharsets.UTF_8);
        this.realm = realm == null || realm.isBlank() ? "Easy Extension Admin" : realm;
    }

    @Override
    public boolean authenticate(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            return false;
        }
        String decoded;
        try {
            decoded = new String(
                    Base64.getDecoder().decode(header.substring(SCHEME.length()).trim()),
                    StandardCharsets.UTF_8);
        } catch (IllegalArgumentException bad) {
            return false;
        }
        int colon = decoded.indexOf(':');
        if (colon < 0) {
            return false;
        }
        byte[] user = decoded.substring(0, colon).getBytes(StandardCharsets.UTF_8);
        byte[] pass = decoded.substring(colon + 1).getBytes(StandardCharsets.UTF_8);
        // no short-circuit: the response time must not tell a wrong username from a wrong password
        return MessageDigest.isEqual(expectedUsernameBytes, user) & MessageDigest.isEqual(expectedPasswordBytes, pass);
    }

    @Override
    public String getChallenge() {
        return "Basic realm=\"" + realm.replace("\"", "\\\"") + "\"";
    }
}
