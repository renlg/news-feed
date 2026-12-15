package com.newsfeed.opinion.controller;

import com.newsfeed.opinion.service.OpinionQueryService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/opinion")
public class OpinionPageController {
    private final OpinionQueryService query;
    public OpinionPageController(OpinionQueryService query) { this.query = query; }
    @GetMapping({"", "/"}) public String overview(Model model) { model.addAllAttributes(query.overview()); return "opinion/overview"; }
    @GetMapping("/topics") public String topics(@RequestParam(defaultValue="0") int page, Model model) { model.addAttribute("topics", query.topicPage(page, 20)); return "opinion/topics"; }
    @GetMapping("/topics/{id}") public String detail(@PathVariable Long id, Model model) { model.addAllAttributes(query.detail(id)); return "opinion/topic-detail"; }
    @GetMapping("/alerts") public String alerts(@RequestParam(defaultValue="open") String status, Model model) { model.addAttribute("status", status); model.addAttribute("alerts", query.alertsForStatus(status)); return "opinion/alerts"; }
    @GetMapping("/sources") public String sources(Model model) { model.addAttribute("sources", query.sourcesWithBatches()); return "opinion/sources"; }
    @GetMapping("/keywords") public String keywords(Model model) { model.addAttribute("keywords", query.allKeywords()); return "opinion/keywords"; }
    @GetMapping("/duplicates") public String duplicates() { return "opinion/duplicates"; }
}
