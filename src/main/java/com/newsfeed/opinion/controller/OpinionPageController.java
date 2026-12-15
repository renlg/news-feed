package com.newsfeed.opinion.controller;

import com.newsfeed.opinion.service.*;
import com.newsfeed.opinion.repository.OpSourceHotBaselineRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
@RequestMapping("/opinion")
public class OpinionPageController {
    private final OpinionQueryService query; private final HotBaselineService baseline; private final HotScoreBackfillService backfill; private final OpSourceHotBaselineRepository baselines;
    public OpinionPageController(OpinionQueryService query, HotBaselineService baseline, HotScoreBackfillService backfill, OpSourceHotBaselineRepository baselines) { this.query = query; this.baseline=baseline; this.backfill=backfill; this.baselines=baselines; }
    @GetMapping({"", "/"}) public String overview(Model model) { model.addAllAttributes(query.overview()); return "opinion/overview"; }
    @GetMapping("/topics") public String topics(@RequestParam(defaultValue="0") int page, Model model) { model.addAttribute("topics", query.topicPage(page, 20)); return "opinion/topics"; }
    @GetMapping("/topics/{id}") public String detail(@PathVariable Long id, Model model) { model.addAllAttributes(query.detail(id)); return "opinion/topic-detail"; }
    @GetMapping("/alerts") public String alerts(@RequestParam(defaultValue="open") String status, Model model) { model.addAttribute("status", status); model.addAttribute("alerts", query.alertsForStatus(status)); return "opinion/alerts"; }
    @GetMapping("/sources") public String sources(Model model) { var rows=query.sourcesWithBatches(); var bs=baselines.findAll(); var byId=rows.stream().collect(java.util.stream.Collectors.toMap(r->r.source().id,r->r.source())); bs.forEach(b->{var s=byId.get(b.sourceId);if(s!=null){b.displayName=s.displayName;b.platform=s.platform;}}); model.addAttribute("sources", rows); model.addAttribute("baselines", bs); return "opinion/sources"; }
    @PostMapping("/admin/refresh-hot-baseline") @ResponseBody public Object refreshBaseline() { return java.util.Map.of("sources", baseline.refresh()); }
    @PostMapping("/admin/backfill-hot-score") @ResponseBody public Object backfillHotScore() { return backfill.backfill(); }
    @GetMapping("/keywords") public String keywords(Model model) { model.addAttribute("keywords", query.allKeywords()); return "opinion/keywords"; }
    @GetMapping("/duplicates") public String duplicates() { return "opinion/duplicates"; }
}
