package com.example.neeews.article.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// 작은 로컬 모델(2.4B)은 JSON을 자주 깨뜨려서, "왜 중요: / 배경: / 용어:"처럼 줄머리로 구분한 글을 받아 읽는다.
record EventExplanation(String whyImportant, String background, List<Term> terms) {

    record Term(String name, String description) {}

    private static final Pattern LABELED_LINE = Pattern.compile("^(왜\\s*중요[^:：]*|배경[^:：]*|(?:핵심|주요)?\\s*용어[^:：]*)[:：]\\s*(.*)$");
    private static final Pattern TERM_SEPARATOR = Pattern.compile("\\s*(?:\\||[:：]|\\s-\\s|\\s–\\s)\\s*");
    private static final Pattern LEADING_MARK = Pattern.compile("^(?:[\\s\\-*•·>#]+|\\d+[.)]\\s*)+");
    // 괄호는 벗기지 않는다. "기준금리(Base Rate)"처럼 이름의 일부인 경우가 많다.
    private static final Pattern WRAPPING_QUOTES = Pattern.compile("^[\"'‘’“”`]+|[\"'‘’“”`]+$");
    private static final int MAX_TERMS = 3;

    // 왜 중요·배경 중 하나라도 없으면 실패로 보고 null을 돌려준다. 반쪽 설명을 저장하면 다음 시간에 다시 만들 기회가 없어진다.
    static EventExplanation parse(String text) {
        if (text == null) return null;
        StringBuilder why = new StringBuilder();
        StringBuilder background = new StringBuilder();
        List<Term> terms = new ArrayList<>();
        StringBuilder current = null;
        boolean inTerms = false;

        for (String rawLine : text.split("\\R")) {
            String line = LEADING_MARK.matcher(rawLine.replace("**", "")).replaceFirst("").strip();
            if (line.isEmpty()) continue;

            Matcher labeled = LABELED_LINE.matcher(line);
            if (!labeled.matches()) {
                // "핵심 용어:" 머리 아래 목록으로 오는 용어는 줄마다 카드 하나다. 배경 글에 붙이지 않는다.
                if (inTerms) addTerm(terms, line);
                else if (current != null) current.append(' ').append(line);
                continue;
            }
            String label = labeled.group(1);
            String content = labeled.group(2).strip();
            if (label.contains("용어")) {
                current = null;
                inTerms = true;
                if (!content.isEmpty()) addTerm(terms, content);
            } else {
                inTerms = false;
                current = label.startsWith("왜") ? why : background;
                if (!current.isEmpty()) current.append(' ');
                current.append(content);
            }
        }

        String whyText = why.toString().strip();
        String backgroundText = background.toString().strip();
        if (whyText.isEmpty() || backgroundText.isEmpty()) return null;
        return new EventExplanation(whyText, backgroundText, List.copyOf(terms));
    }

    private static void addTerm(List<Term> terms, String content) {
        Term term = parseTerm(content);
        if (term != null && terms.size() < MAX_TERMS) terms.add(term);
    }

    private static Term parseTerm(String content) {
        String[] parts = TERM_SEPARATOR.split(content, 2);
        if (parts.length < 2) return null;
        String name = WRAPPING_QUOTES.matcher(parts[0].strip()).replaceAll("").strip();
        String description = parts[1].strip();
        if (name.isEmpty() || description.isEmpty()) return null;
        return new Term(name, description);
    }
}
