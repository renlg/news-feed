package com.newsfeed.opinion;
import com.newsfeed.opinion.model.OpKeyword; import com.newsfeed.opinion.service.KeywordMatcher; import org.junit.jupiter.api.Test; import static org.junit.jupiter.api.Assertions.*;
class KeywordMatcherTest { @Test void modesAndDisabledWork(){var m=new KeywordMatcher();var k=new OpKeyword();k.word="地震";k.enabled=true;k.matchType="contains";assertTrue(m.matches(k,"甘肃地震"));k.matchType="exact";assertTrue(m.matches(k,"地震"));k.matchType="regex";k.word="地震|暴雨";assertTrue(m.matches(k,"北京暴雨"));k.enabled=false;assertFalse(m.matches(k,"暴雨"));} }
