package com.example.renderspringai.controller;

import com.example.renderspringai.service.GroqLunchService;
import com.example.renderspringai.service.GroqLunchService.RecommendationException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.List;

@Controller
public class HomeController {

    private static final List<String> CUISINES =
            List.of("상관없음", "한식", "중식", "일식", "양식", "분식");
    private static final List<String> MOODS =
            List.of("아무거나", "든든하게", "가볍게", "매콤하게", "따뜻하게", "간편하게");

    private final GroqLunchService lunchService;

    public HomeController(GroqLunchService lunchService) {
        this.lunchService = lunchService;
    }

    @GetMapping("/")
    public String home(Model model) {
        preparePage(model, CUISINES.getFirst(), MOODS.getFirst());
        return "index";
    }

    @PostMapping("/recommend")
    public String recommend(
            @RequestParam(defaultValue = "상관없음") String cuisine,
            @RequestParam(defaultValue = "아무거나") String mood,
            Model model) {
        if (!CUISINES.contains(cuisine) || !MOODS.contains(mood)) {
            preparePage(model, CUISINES.getFirst(), MOODS.getFirst());
            model.addAttribute("error", "제공된 음식 종류와 취향 중에서 선택해 주세요.");
            return "index";
        }

        preparePage(model, cuisine, mood);
        try {
            model.addAttribute("menus", lunchService.recommend(cuisine, mood));
        } catch (RecommendationException e) {
            model.addAttribute("error", e.getMessage());
        }
        return "index";
    }

    private void preparePage(Model model, String cuisine, String mood) {
        model.addAttribute("cuisines", CUISINES);
        model.addAttribute("moods", MOODS);
        model.addAttribute("cuisine", cuisine);
        model.addAttribute("mood", mood);
        model.addAttribute("configured", lunchService.isConfigured());
        model.addAttribute("menus", List.of());
    }
}
