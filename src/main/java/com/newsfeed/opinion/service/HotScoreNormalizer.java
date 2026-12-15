package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpRawItem;
import com.newsfeed.opinion.model.OpSourceHotBaseline;
import com.newsfeed.opinion.repository.OpSourceHotBaselineRepository;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
public class HotScoreNormalizer {
    private final OpSourceHotBaselineRepository baselines;
    public HotScoreNormalizer(OpSourceHotBaselineRepository baselines) { this.baselines = baselines; }
    public HotScoreNormalizer() { this.baselines = null; }
    public void normalize(List<OpRawItem> items) {
        int n = items.size(); if (n == 0) return;
        Map<Long, OpSourceHotBaseline> baselineMap = baselines == null ? new HashMap<>() : baselines.findAll().stream().collect(java.util.stream.Collectors.toMap(b -> b.sourceId, b -> b));
        List<Long> values = items.stream().map(i -> i.hotValue).filter(Objects::nonNull).sorted().toList();
        long max = values.stream().mapToLong(Long::longValue).max().orElse(0);
        int rankMax = items.stream().map(i -> i.rank).filter(Objects::nonNull).max(Integer::compareTo).orElse(1);
        for (OpRawItem item : items) {
            OpSourceHotBaseline b = baselineMap.get(item.sourceId);
            if (item.hotValue != null && usable(b)) item.hotScore = baselineScore(item.hotValue, b);
            else if (item.hotValue != null && max > 0) {
                long lessOrEqual = values.stream().filter(v -> v <= item.hotValue).count();
                double pct = (double) lessOrEqual / n, mag = (double) item.hotValue / max;
                item.hotScore = clamp((int)Math.round(100 * (.6 * pct + .4 * mag)));
            } else if (item.rank != null) {
                // Absolute rank decay: rank 1=100, rank 50=2, independent of batch mates.
                item.hotScore = clamp((int)Math.round(100 * (1 - (item.rank - 1) / 50.0)));
            } else if (item.hotValue != null) {
                // hotValue present but max <= 0 (i.e. every value in the batch is <= 0).
                // A lone item is by definition the hottest of its batch -> 100, exactly like
                // the n == 1 case; anything else has no usable magnitude so stays unknown.
                item.hotScore = n == 1 ? 100 : null;
            } else item.hotScore = null;
        }
    }
    private boolean usable(OpSourceHotBaseline b) { return b != null && b.sampleCount != null && b.sampleCount >= 30 && b.p99 != null; }
    private int baselineScore(long v, OpSourceHotBaseline b) {
        if (v <= b.minValue) return 0; if (v >= b.p99) return 100;
        long[] xs={b.minValue,b.p50 == null ? b.minValue : b.p50,b.p75 == null ? b.p50 : b.p75,b.p90 == null ? b.p75 : b.p90,b.p99}; int[] ys={0,50,70,90,99};
        double prevX=xs[0]; int prevY=ys[0];
        for(int j=1;j<xs.length;j++) { if(xs[j] <= prevX) continue; if(v<=xs[j]) return clamp((int)Math.round(prevY+(v-prevX)*(ys[j]-prevY)/(double)(xs[j]-prevX))); prevX=xs[j]; prevY=ys[j]; }
        return 100;
    }
    private int clamp(int v) { return Math.max(0, Math.min(100, v)); }
}
