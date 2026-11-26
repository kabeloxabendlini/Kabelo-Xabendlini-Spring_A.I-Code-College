package com.example.boardgamebuddy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

@Service
public class BoardGameKnowledgeBase {

    private final List<Fact> facts;

    public BoardGameKnowledgeBase(ObjectMapper objectMapper)
            throws IOException {

        var resource = new ClassPathResource(
                "knowledge/board-game-facts.json"
        );

        var knowledgeBase = objectMapper.readValue(
                resource.getInputStream(),
                KnowledgeBaseData.class
        );

        this.facts = knowledgeBase.facts();
    }

    public Optional<String> findVerifiedAnswer(String question) {

        String normalizedQuestion = normalize(question);

        Fact bestMatch = null;
        int bestMatchLength = 0;

        for (Fact fact : facts) {

            String game = normalize(fact.game());

            if (!normalizedQuestion.contains(game)) {
                continue;
            }

            for (String term : fact.matchTerms()) {

                String normalizedTerm = normalize(term);

                if (normalizedQuestion.contains(normalizedTerm)
                        && normalizedTerm.length() > bestMatchLength) {

                    bestMatch = fact;
                    bestMatchLength = normalizedTerm.length();
                }
            }
        }

        if (bestMatch != null) {
            return Optional.of(bestMatch.verifiedAnswer());
        }

        return Optional.empty();
    }

    private String normalize(String text) {

        return text.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9 ]", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }

    private record KnowledgeBaseData(List<Fact> facts) {
    }

    private record Fact(
            String game,
            String topic,
            List<String> matchTerms,
            String verifiedAnswer
    ) {
    }
}