package com.newsfeed.service;
public final class FetchBackoff {
    private FetchBackoff() {}
    public static int delayMinutes(int n) { return n <= 0 ? 15 : (int)Math.min(240L, 15L << Math.min(n - 1, 4)); }
}
