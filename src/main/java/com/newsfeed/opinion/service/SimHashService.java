package com.newsfeed.opinion.service;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class SimHashService {
    public long hash(String text) {
        Map<String, Integer> tokens = new HashMap<>();
        String value = text == null ? "" : text.replaceAll("\\s+", "").replace("已", "").toLowerCase();
        for (int i = 0; i < value.length();) {
            int end = value.offsetByCodePoints(i, 1);
            if (end >= value.length()) break;
            int next = value.offsetByCodePoints(end, 1);
            tokens.merge(value.substring(i, next), 1, Integer::sum);
            i = end;
        }
        int[] votes = new int[64];
        tokens.forEach((token, weight) -> {
            long hash = fnv1a(token);
            for (int bit = 0; bit < 64; bit++) {
                votes[bit] += ((hash >>> bit) & 1L) == 1L ? weight : -weight;
            }
        });
        long result = 0;
        for (int bit = 0; bit < 64; bit++) if (votes[bit] >= 0) result |= 1L << bit;
        return result;
    }
    private long fnv1a(String value) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            hash ^= b & 0xffL;
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
