package com.newsfeed.opinion.service;

import com.newsfeed.opinion.model.OpKeyword;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
public class KeywordMatcher {
    public boolean matches(OpKeyword keyword, String text) {
        if (keyword == null || !Boolean.TRUE.equals(keyword.enabled) || text == null) return false;
        String word = keyword.word == null ? "" : keyword.word;
        return switch (keyword.matchType == null ? "contains" : keyword.matchType.toLowerCase(Locale.ROOT)) {
            case "exact" -> text.trim().equalsIgnoreCase(word.trim());
            case "regex" -> Pattern.compile(word, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(text).find();
            default -> text.toLowerCase(Locale.ROOT).contains(word.toLowerCase(Locale.ROOT));
        };
    }
}
