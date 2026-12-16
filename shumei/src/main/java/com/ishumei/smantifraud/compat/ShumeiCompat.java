package com.ishumei.smantifraud.compat;

import android.security.KeyStoreException;
import java.io.IOException;

public final class ShumeiCompat {
    private ShumeiCompat() {}

    public static KeyStoreException abb_c(Object obj) {
        return (KeyStoreException) obj;
    }

    public static void abb_n(String msg) {
        throw new IllegalArgumentException(msg);
    }

    public static void abb_r(String msg) throws IOException {
        throw new IOException(msg);
    }

    public static void mt0_g(String msg) {
        throw new IllegalStateException(msg);
    }

    public static void rn8_p(String msg, Throwable cause) {
        throw new RuntimeException(msg, cause);
    }

    public static String j03_l(StringBuilder sb, String a, String b) {
        sb.append(a);
        sb.append(b);
        return sb.toString();
    }

    public static String nf1_k(String a, String b) {
        return a + b;
    }

    public static StringBuilder np4_k(String a, String b) {
        return new StringBuilder().append(a).append(b);
    }

    public static String q47_j(int value, String prefix) {
        return prefix + value;
    }
}
