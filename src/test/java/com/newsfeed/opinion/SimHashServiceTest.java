package com.newsfeed.opinion;
import com.newsfeed.opinion.service.SimHashService;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SimHashServiceTest {
 @Test void similarTitlesAreNear(){var s=new SimHashService();assertTrue(Long.bitCount(s.hash("北京暴雨致 3 人遇难")^s.hash("北京暴雨已致 3 人遇难"))<=3);}
 @Test void unrelatedTitlesAreFar(){var s=new SimHashService();assertTrue(Long.bitCount(s.hash("北京暴雨致 3 人遇难")^s.hash("量子计算机芯片出口政策调整"))>20);}
}
