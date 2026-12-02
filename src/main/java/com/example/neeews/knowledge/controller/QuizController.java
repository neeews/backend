package com.example.neeews.knowledge.controller;

import com.example.neeews.knowledge.dto.response.QuizQuestionResponse;
import com.example.neeews.knowledge.service.WeeklyQuizService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/quizzes")
@RequiredArgsConstructor
public class QuizController {

    private final WeeklyQuizService weeklyQuizService;

    @GetMapping("/weekly")
    public ResponseEntity<Map<String, List<QuizQuestionResponse>>> getWeeklyQuiz() {
        return ResponseEntity.ok(Map.of("questions", weeklyQuizService.getWeeklyQuiz()));
    }
}
