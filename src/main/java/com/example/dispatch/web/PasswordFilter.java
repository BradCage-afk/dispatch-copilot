package com.example.dispatch.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * Optional shared password for a public deployment (there is no other login). Set DISPATCH_PASSWORD and the browser
 * asks for it once (any user name); unset, the filter does nothing. /api/health stays open for the host's checks.
 */
@Component
public class PasswordFilter extends OncePerRequestFilter {
    private final byte[] expected;

    public PasswordFilter(@Value("${dispatch.password:${DISPATCH_PASSWORD:}}") String password) {
        this.expected = password.isBlank() ? null : password.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return expected == null || "/api/health".equals(request.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        if (authorized(req.getHeader("Authorization"))) {
            chain.doFilter(req, res);
            return;
        }
        res.setHeader("WWW-Authenticate", "Basic realm=\"Dispatch Copilot\", charset=\"UTF-8\"");
        res.sendError(HttpServletResponse.SC_UNAUTHORIZED);
    }

    private boolean authorized(String header) {
        if (header == null || !header.startsWith("Basic ")) return false;
        try {
            String decoded = new String(Base64.getDecoder().decode(header.substring(6).trim()), StandardCharsets.UTF_8);
            int colon = decoded.indexOf(':');
            if (colon < 0) return false;
            return MessageDigest.isEqual(expected, decoded.substring(colon + 1).getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
