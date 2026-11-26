package com.example.boardgamebuddy;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.context.annotation.Primary;
import org.springframework.retry.annotation.Recover;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;

import java.util.Locale;
import java.util.Optional;

@Service
@Primary
public class SelfEvaluatingBoardGameService implements BoardGameService {

    private final ChatClient chatClient;
    private final ChatClient evaluatorClient;
    private final BoardGameKnowledgeBase knowledgeBase;

    public SelfEvaluatingBoardGameService(
            ChatClient.Builder chatClientBuilder,
            BoardGameKnowledgeBase knowledgeBase) {

        this.knowledgeBase = knowledgeBase;

        var chatOptions = ChatOptions.builder()
                .model("gemma:2b")
                .build();

        this.chatClient = chatClientBuilder
                .defaultOptions(chatOptions)
                .build();

        this.evaluatorClient = chatClientBuilder.clone()
                .defaultOptions(chatOptions)
                .build();
    }

    @Override
    @Retryable(retryFor = AnswerNotRelevantException.class)
    public Answer askQuestion(Question question) {

        // First, check the trusted local knowledge base.
        Optional<String> verifiedAnswer =
                knowledgeBase.findVerifiedAnswer(question.question());

        if (verifiedAnswer.isPresent()) {

            System.out.println(
                    "DEBUG - Answer retrieved from local knowledge base."
            );

            return new Answer(verifiedAnswer.get());
        }

        // If no verified fact exists, ask Ollama.
        System.out.println(
                "DEBUG - No verified knowledge-base answer found."
        );

        var answerText = chatClient.prompt()
                .system("""
                        You are a board game assistant.

                        Answer the user's question as accurately as possible.

                        Do not invent board game rules, components,
                        resources, or gameplay mechanics.

                        If you do not know the answer, say so clearly.

                        Keep your answer concise.
                        """)
                .user(question.question())
                .call()
                .content();

        System.out.println("DEBUG - Generated answer: " + answerText);

        // Check whether the generated answer addresses the question.
        evaluateRelevancy(question, answerText);

        // The answer has not been independently fact-checked.
        System.out.println(
                "DEBUG - Returning an unverified AI-generated answer."
        );

        return new Answer(
                "UNVERIFIED AI-GENERATED ANSWER: "
                        + answerText
                        + "\n\nThis answer has not been independently "
                        + "verified against the local knowledge base."
        );
    }

    @Recover
    public Answer recover(AnswerNotRelevantException exception) {

        System.out.println(
                "DEBUG - Relevancy check failed. Recovery method called."
        );

        return new Answer(
                "I'm sorry, I wasn't able to provide a relevant answer."
        );
    }

    private void evaluateRelevancy(
            Question question,
            String answerText) {

        String evaluationPrompt = """
                You are a strict and critical answer evaluator.

                Your task is to determine whether the answer adequately
                addresses the exact question asked.

                QUESTION:
                %s

                ANSWER:
                %s

                Evaluation rules:

                1. Identify exactly what information the question requests.
                2. Check whether the answer provides that information.
                3. Do not accept an answer merely because it discusses
                   the same subject or mentions related keywords.
                4. Reject answers that avoid the question, contradict
                   themselves, or provide an unrelated explanation.
                5. If the answer omits the essential information requested,
                   reject it.
                6. If you are uncertain, reject it.

                IMPORTANT:
                You are evaluating relevance only.
                Do not confuse relevance with factual accuracy.

                Return exactly one word:

                YES - only if the answer adequately addresses the question.
                NO - if it does not.

                Do not provide an explanation.
                Do not include any other text.
                """.formatted(question.question(), answerText);

        String evaluationResponse = evaluatorClient.prompt()
                .user(evaluationPrompt)
                .call()
                .content();

        String normalizedResponse = evaluationResponse == null
                ? ""
                : evaluationResponse.strip().toUpperCase(Locale.ROOT);

        String firstWord = normalizedResponse
                .split("\\s+", 2)[0]
                .replaceAll("[^A-Z]", "");

        boolean relevant = firstWord.equals("YES");

        System.out.println(
                "DEBUG - Relevancy response: " + evaluationResponse
        );

        System.out.println(
                "DEBUG - Relevancy passed: " + relevant
        );

        	        if (!relevant) {
        throw new AnswerNotRelevantException(
                question.question(),
                answerText
    	    );
	}
    }
}