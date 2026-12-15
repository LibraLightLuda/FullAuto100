package dev.fullauto.mobile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MemberKey {
    private static final Pattern READY = Pattern.compile("\"ready\\.([1-9][0-9]{0,19})\"");

    static String fromProbe(String json) {
        Matcher match = READY.matcher(json == null ? "" : json);
        return match.matches() ? match.group(1) : "";
    }

    static String digest(String number) {
        if (!number.matches("[1-9][0-9]{0,19}")) throw new IllegalArgumentException("Invalid member");
        try {
            MessageDigest hash = MessageDigest.getInstance("SHA-256");
            return Base64.getEncoder().encodeToString(hash.digest(number.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }
}
