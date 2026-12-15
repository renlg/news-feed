package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpRawItem;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class HotScoreNormalizer {
    public void normalize(List<OpRawItem> items) {
        int n = items.size(); if (n == 0) return;
        List<Long> values = items.stream().map(i -> i.hotValue).filter(Objects::nonNull).sorted().toList();
        long max = values.stream().mapToLong(Long::longValue).max().orElse(0);
        int rankMax = items.stream().map(i -> i.rank).filter(Objects::nonNull).max(Integer::compareTo).orElse(1);
        for (OpRawItem item : items) {
            if (item.hotValue != null && max > 0) {
                long lessOrEqual = values.stream().filter(v -> v <= item.hotValue).count();
                double pct = (double) lessOrEqual / n, mag = (double) item.hotValue / max;
                item.hotScore = clamp((int)Math.round(100 * (.6 * pct + .4 * mag)));
            } else if (item.rank != null) {
                item.hotScore = clamp((int)Math.round(100 * (1 - (double)(item.rank - 1) / Math.max(1, rankMax))));
            } else if (item.hotValue != null) {
                // hotValue present but max <= 0 (i.e. every value in the batch is <= 0).
                // A lone item is by definition the hottest of its batch -> 100, exactly like
                // the n == 1 case; anything else has no usable magnitude so stays unknown.
                item.hotScore = n == 1 ? 100 : null;
            } else item.hotScore = null;
        }
    }
    private int clamp(int v) { return Math.max(0, Math.min(100, v)); }
}
