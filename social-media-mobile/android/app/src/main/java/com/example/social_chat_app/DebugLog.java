package com.example.social_chat_app;

/** Debug-build logging. Release builds log nothing: these messages include caller ids and names. */
final class DebugLog {
    private DebugLog() {}

    static void print(String message) {
        if (BuildConfig.DEBUG) System.out.println(message);
    }

    static void print(Throwable error) {
        if (BuildConfig.DEBUG) error.printStackTrace();
    }
}
