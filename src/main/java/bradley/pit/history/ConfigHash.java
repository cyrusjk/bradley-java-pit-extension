/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/**
 * The digest of a run's mutation configuration: the mutator set and the active feature strings,
 * folded into one hash. A config change must read as a re-baseline, never as thousands of status
 * transitions (P4.1 I3), so the delta is only ever diffed within one config.
 */
public final class ConfigHash {

    private ConfigHash() {}

    public static String of(Collection<String> mutators, Collection<String> features) {
        List<String> parts = new ArrayList<>();
        if (mutators != null) {
            parts.addAll(mutators);
        }
        if (features != null) {
            parts.addAll(features);
        }
        Collections.sort(parts);
        return sha256Hex(String.join(",", parts));
    }

    private static String sha256Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
