package com.example.neeews.knowledge.service;

import com.example.neeews.article.domain.PublishedTime;
import com.example.neeews.knowledge.domain.KnowledgeCard;
import com.example.neeews.knowledge.dto.response.QuizQuestionResponse;
import com.example.neeews.knowledge.repository.KnowledgeCardRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// LLM으로 문제를 만들지 않는다. 작은 모델은 오답 보기를 그럴듯하게 만들지 못하고 틀린 정답을 내기도 해서,
// 이미 저장된 카드의 설명을 문제로, 다른 카드의 용어를 오답 보기로 쓴다.
@Service
@RequiredArgsConstructor
public class WeeklyQuizService {

    private static final int QUIZ_WINDOW_DAYS = 7;
    private static final int QUIZ_SIZE = 5;
    private static final int OPTION_COUNT = 4;
    private static final int DISTRACTOR_POOL_SIZE = 100;
    private static final String MASK = "○○";

    private final KnowledgeCardRepository knowledgeCardRepository;

    // 같은 날에는 몇 번을 열어도 같은 문제가 나와야 한다. 날짜로 섞고, 오늘 생긴 카드는 내일 퀴즈부터 넣는다.
    @Transactional(readOnly = true)
    public List<QuizQuestionResponse> getWeeklyQuiz() {
        LocalDateTime today = PublishedTime.startOfToday();
        List<KnowledgeCard> recent = knowledgeCardRepository.findByCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByCreatedAtDesc(
                today.minusDays(QUIZ_WINDOW_DAYS), today);
        List<KnowledgeCard> pool = knowledgeCardRepository.findByCreatedAtLessThanOrderByCreatedAtDesc(
                today, PageRequest.of(0, DISTRACTOR_POOL_SIZE));
        return buildQuestions(recent, pool, PublishedTime.today().toEpochDay());
    }

    static List<QuizQuestionResponse> buildQuestions(List<KnowledgeCard> recent, List<KnowledgeCard> pool, long seed) {
        Random random = new Random(seed);
        List<KnowledgeCard> answers = new ArrayList<>(recent);
        Collections.shuffle(answers, random);

        List<QuizQuestionResponse> questions = new ArrayList<>();
        for (KnowledgeCard answer : answers) {
            if (questions.size() >= QUIZ_SIZE) break;
            Set<String> seen = new HashSet<>(Set.of(key(answer.getTerm())));
            List<String> distractors = new ArrayList<>(pool.stream()
                    .map(KnowledgeCard::getTerm)
                    .filter(term -> seen.add(key(term)))
                    .toList());
            if (distractors.size() < OPTION_COUNT - 1) continue;
            Collections.shuffle(distractors, random);

            List<String> options = new ArrayList<>(distractors.subList(0, OPTION_COUNT - 1));
            options.add(answer.getTerm());
            Collections.shuffle(options, random);
            questions.add(QuizQuestionResponse.of(answer, mask(answer.getExplanation(), answer.getTerm()), options));
        }
        return questions;
    }

    // 띄어쓰기만 다른 용어("기준 금리"/"기준금리")가 정답과 오답에 같이 나오지 않게 같은 용어로 본다.
    private static String key(String term) {
        return term.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
    }

    // 설명 안에 용어가 그대로 들어 있으면 문제가 정답을 알려 주게 된다. 띄어쓰기가 달라도 가린다.
    static String mask(String explanation, String term) {
        String flexible = term.replaceAll("\\s+", "").codePoints()
                .mapToObj(Character::toString)
                .map(Pattern::quote)
                .collect(Collectors.joining("\\s*"));
        return Pattern.compile(flexible, Pattern.CASE_INSENSITIVE)
                .matcher(explanation)
                .replaceAll(Matcher.quoteReplacement(MASK));
    }
}
