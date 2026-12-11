package com.newsfeed.opinion.controller;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
@Controller @RequestMapping("/opinion") public class OpinionPageController {
    @GetMapping({"", "/"}) public String overview() { return "opinion/overview"; }
    @GetMapping("/topics") public String topics() { return "opinion/topics"; }
    @GetMapping("/topics/{id}") public String detail() { return "opinion/topic-detail"; }
    @GetMapping("/alerts") public String alerts() { return "opinion/alerts"; }
    @GetMapping("/sources") public String sources() { return "opinion/sources"; }
    @GetMapping("/keywords") public String keywords() { return "opinion/keywords"; }
}
