package com.socialmedia.social.config;

/** Keeps credentials and private content out of logs: show enough to correlate an event, never enough to use it. */
public final class LogSafe {
    private LogSafe() {}
    /** First 6 characters only, e.g. a session id "a1b2c3…". */
    public static String mask(String secret) { return secret == null ? "null" : secret.substring(0, Math.min(6, secret.length())) + "…"; }
}
