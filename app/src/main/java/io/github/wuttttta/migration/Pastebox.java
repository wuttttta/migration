package io.github.wuttttta.migration;

import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Sends the app list through pastebox, encrypted on the phone.
 *
 * The old phone makes a random AES-256 key, encrypts the (deflated) list with AES-GCM and
 * uploads only the ciphertext. The QR code carries the paste code and the key:
 *   MIG2.&lt;paste code&gt;.&lt;key, base64url&gt;
 * The server never sees the key, so it can't read the list. Pastes expire after 7 days.
 * Paste content: "MIG2:" + base64url(12-byte IV + ciphertext with GCM tag), no line breaks.
 */
final class Pastebox {
    private static final String BASE = "https://paste.chatstats.wtf/";
    private static final String PREFIX = "MIG2:";
    private static final byte[] AAD = "migration list v2".getBytes(StandardCharsets.UTF_8);
    private static final int B64 = Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP;
    static final Pattern CODE = Pattern.compile(
            "MIG2\\.((?:[A-Z0-9]{8}|[A-Za-z0-9]{10}))\\.([A-Za-z0-9_-]{43})(?![A-Za-z0-9_-])");

    private Pastebox() {}

    /** Encrypts and uploads; returns the text for the QR code. */
    static String upload(byte[] plain) throws IOException, GeneralSecurityException {
        SecureRandom rnd = new SecureRandom();
        byte[] key = new byte[32];
        byte[] iv = new byte[12];
        rnd.nextBytes(key);
        rnd.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        c.updateAAD(AAD);
        byte[] ct = c.doFinal(plain);
        byte[] blob = new byte[iv.length + ct.length];
        System.arraycopy(iv, 0, blob, 0, iv.length);
        System.arraycopy(ct, 0, blob, iv.length, ct.length);
        String content = PREFIX + Base64.encodeToString(blob, B64);

        // urlencoded, not multipart, so the content arrives byte for byte.
        byte[] body = ("content=" + URLEncoder.encode(content, "UTF-8") + "&expiry_days=7")
                .getBytes(StandardCharsets.UTF_8);
        HttpURLConnection http = open(new URL(BASE + "api/"));
        try {
            http.setRequestMethod("POST");
            http.setDoOutput(true);
            http.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            http.setFixedLengthStreamingMode(body.length);
            try (OutputStream out = http.getOutputStream()) {
                out.write(body);
            }
            int status = http.getResponseCode();
            if (status != 201) throw new IOException("pastebox answered " + status);
            String url = new String(read(http.getInputStream()), StandardCharsets.UTF_8).trim();
            String code = url.substring(url.lastIndexOf('/') + 1).trim();
            if (!code.matches("^(?:[A-Z0-9]{8}|[A-Za-z0-9]{10})$")) throw new IOException("bad paste code");
            return "MIG2." + code + "." + Base64.encodeToString(key, B64);
        } finally {
            http.disconnect();
        }
    }

    /** A MIG2 code found in the text, or null. */
    static Matcher find(String text) {
        if (text == null) return null;
        Matcher m = CODE.matcher(text);
        return m.find() ? m : null;
    }

    /** Downloads and decrypts; returns the deflated list. */
    static byte[] download(String code, String keyB64) throws IOException, GeneralSecurityException {
        byte[] key = Base64.decode(keyB64, B64);
        if (key.length != 32) throw new GeneralSecurityException("bad key");
        HttpURLConnection http = open(new URL(BASE + code + ".txt"));
        String content;
        try {
            int status = http.getResponseCode();
            if (status == 404) throw new IOException("expired");
            if (status != 200) throw new IOException("pastebox answered " + status);
            content = new String(read(http.getInputStream()), StandardCharsets.UTF_8).trim();
        } finally {
            http.disconnect();
        }
        if (!content.startsWith(PREFIX)) throw new GeneralSecurityException("not a migration list");
        byte[] blob = Base64.decode(content.substring(PREFIX.length()), B64);
        if (blob.length < 12 + 16) throw new GeneralSecurityException("too short");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, blob, 0, 12));
        c.updateAAD(AAD);
        return c.doFinal(Arrays.copyOfRange(blob, 12, blob.length));
    }

    private static HttpURLConnection open(URL url) throws IOException {
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setConnectTimeout(15000);
        http.setReadTimeout(20000);
        http.setUseCaches(false);
        return http;
    }

    private static byte[] read(InputStream in) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) > 0) {
                out.write(buf, 0, n);
                if (out.size() > 2 << 20) throw new IOException("too big");
            }
            return out.toByteArray();
        }
    }
}
