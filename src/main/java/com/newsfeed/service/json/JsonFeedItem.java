package com.newsfeed.service.json;

import java.time.LocalDateTime;

public record JsonFeedItem(String externalId, String title, String url, String author,
                           String contentText, Integer rank, Long hotValue, String label,
                           String extraJson, LocalDateTime publishedAt) {
}
