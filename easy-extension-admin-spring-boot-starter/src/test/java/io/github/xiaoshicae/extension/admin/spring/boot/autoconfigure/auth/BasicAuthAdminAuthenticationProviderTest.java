package io.github.xiaoshicae.extension.admin.spring.boot.autoconfigure.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BasicAuthAdminAuthenticationProviderTest {

    private static HttpServletRequest requestWithHeader(String authHeader) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getHeader("Authorization")).thenReturn(authHeader);
        return req;
    }

    private static String basic(String user, String pass) {
        String creds = user + ":" + pass;
        return "Basic " + Base64.getEncoder().encodeToString(creds.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void acceptsValidCredentials() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        assertTrue(p.authenticate(requestWithHeader(basic("admin", "s3cr3t"))));
    }

    @Test
    void schemeIsCaseInsensitive() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        String credentials = basic("admin", "s3cr3t").substring("Basic ".length());
        assertTrue(p.authenticate(requestWithHeader("basic " + credentials)));
        assertTrue(p.authenticate(requestWithHeader("BASIC " + credentials)));
        assertFalse(p.authenticate(requestWithHeader("Basic")));
    }

    @Test
    void rejectsWrongPassword() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        assertFalse(p.authenticate(requestWithHeader(basic("admin", "wrong"))));
    }

    @Test
    void rejectsWrongUsername() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        assertFalse(p.authenticate(requestWithHeader(basic("root", "s3cr3t"))));
    }

    @Test
    void rejectsMissingHeader() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        assertFalse(p.authenticate(requestWithHeader(null)));
    }

    @Test
    void rejectsNonBasicScheme() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        assertFalse(p.authenticate(requestWithHeader("Bearer abcd")));
    }

    @Test
    void rejectsMalformedBase64() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        assertFalse(p.authenticate(requestWithHeader("Basic !!!not-base64!!!")));
    }

    @Test
    void rejectsNoColon() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "Admin");
        String raw = Base64.getEncoder().encodeToString("noColonAtAll".getBytes(StandardCharsets.UTF_8));
        assertFalse(p.authenticate(requestWithHeader("Basic " + raw)));
    }

    @Test
    void passwordContainingColonIsSupported() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "a:b:c", "Admin");
        assertTrue(p.authenticate(requestWithHeader(basic("admin", "a:b:c"))));
    }

    @Test
    void usernameContainingColonIsSupported() {
        var p = new BasicAuthAdminAuthenticationProvider("corp:ops", "s3cr3t", "Admin");
        assertTrue(p.authenticate(requestWithHeader(basic("corp:ops", "s3cr3t"))));
        assertFalse(p.authenticate(requestWithHeader(basic("corp", "s3cr3t"))));
        assertFalse(p.authenticate(requestWithHeader(basic("ops", "s3cr3t"))));
    }

    @Test
    void credentialsAreReadAsUtf8() {
        var p = new BasicAuthAdminAuthenticationProvider("运维", "pässword", "Admin");
        assertTrue(p.authenticate(requestWithHeader(basic("运维", "pässword"))));
        String latin1 = Base64.getEncoder().encodeToString("ops:pässword".getBytes(StandardCharsets.ISO_8859_1));
        assertFalse(new BasicAuthAdminAuthenticationProvider("ops", "pässword", "Admin").authenticate(requestWithHeader("Basic " + latin1)));
    }

    @Test
    void challengeIncludesRealm() {
        var p = new BasicAuthAdminAuthenticationProvider("admin", "s3cr3t", "My Realm");
        assertEquals("Basic realm=\"My Realm\"", p.getChallenge());
    }

    @Test
    void rejectsIncompleteCredentialsAtConstruction() {
        assertRejected("username must not be empty", null, "pw");
        assertRejected("username must not be empty", "", "pw");
        assertRejected("password must not be empty", "admin", null);
        assertRejected("password must not be empty", "admin", "");
    }

    private static void assertRejected(String message, String username, String password) {
        assertEquals(message, assertThrows(IllegalArgumentException.class,
                () -> new BasicAuthAdminAuthenticationProvider(username, password, "r")).getMessage());
    }
}
