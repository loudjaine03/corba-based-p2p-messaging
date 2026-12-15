package com.directtalk.util;

import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Central input validation. Everything that arrives from the network
 * (CORBA calls, UDP discovery packets) or from the browser (WebSocket)
 * passes through here before it is used or stored.
 */
public final class Validator {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_.-]{3,32}$");
    private static final Pattern PEER_ID = Pattern.compile("^[0-9a-f]{32}$");
    private static final Pattern UUID = Pattern.compile(
        "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$");
    private static final Pattern IOR = Pattern.compile("^IOR:[0-9a-fA-F]{16,8000}$");

    public static final int MAX_TEXT_CHARS = 4000;
    public static final int MIN_PASSWORD_CHARS = 8;
    public static final int MAX_PASSWORD_CHARS = 256;
    /** Messages may not claim to come from the future (clock skew tolerance). */
    public static final long MAX_FUTURE_SKEW_MS = 5 * 60 * 1000L;

    private Validator() {}

    public static String username(String s) {
        if (s == null || !USERNAME.matcher(s).matches()) {
            throw new ValidationException("Username must be 3-32 characters: letters, digits, _ . -");
        }
        return s;
    }

    public static String password(String s) {
        if (s == null || s.length() < MIN_PASSWORD_CHARS || s.length() > MAX_PASSWORD_CHARS) {
            throw new ValidationException("Password must be " + MIN_PASSWORD_CHARS + "-" + MAX_PASSWORD_CHARS + " characters");
        }
        return s;
    }

    public static String peerId(String s) {
        if (s == null || !PEER_ID.matcher(s).matches()) {
            throw new ValidationException("Invalid peer id");
        }
        return s;
    }

    public static String messageId(String s) {
        if (s == null || !UUID.matcher(s).matches()) {
            throw new ValidationException("Invalid message id");
        }
        return s;
    }

    public static String ior(String s) {
        if (s == null || !IOR.matcher(s.trim()).matches()) {
            throw new ValidationException("Invalid CORBA object reference (must start with IOR:)");
        }
        return s.trim();
    }

    /** Message text: length limit and no control characters except newline and tab. */
    public static String text(String s) {
        if (s == null || s.isEmpty()) throw new ValidationException("Message is empty");
        if (s.length() > MAX_TEXT_CHARS) throw new ValidationException("Message longer than " + MAX_TEXT_CHARS + " characters");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isISOControl(c) && c != '\n' && c != '\t' && c != '\r') {
                throw new ValidationException("Message contains control characters");
            }
        }
        if (s.trim().isEmpty()) throw new ValidationException("Message is empty");
        return s;
    }

    /** Decodes Base64 and checks the decoded length is within [min, max]. */
    public static byte[] base64(String s, int minLen, int maxLen, String what) {
        if (s == null) throw new ValidationException(what + " missing");
        byte[] b;
        try {
            b = Base64.getDecoder().decode(s);
        } catch (IllegalArgumentException e) {
            throw new ValidationException(what + " is not valid Base64");
        }
        if (b.length < minLen || b.length > maxLen) {
            throw new ValidationException(what + " has invalid length");
        }
        return b;
    }

    public static long timestamp(long ts) {
        long now = System.currentTimeMillis();
        if (ts <= 0 || ts > now + MAX_FUTURE_SKEW_MS) {
            throw new ValidationException("Timestamp out of range");
        }
        return ts;
    }

    public static int limit(Object raw, int def, int max) {
        if (raw == null) return def;
        int v;
        try {
            v = Integer.parseInt(raw.toString());
        } catch (NumberFormatException e) {
            throw new ValidationException("Invalid number");
        }
        return Math.max(1, Math.min(max, v));
    }

    public static final class ValidationException extends RuntimeException {
        public ValidationException(String msg) {
            super(msg);
        }
    }
}
