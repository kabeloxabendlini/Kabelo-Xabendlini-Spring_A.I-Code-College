package com.example.boardgamebuddy;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

import static org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor.FILTER_EXPRESSION;

@Service
public class SpringAiBoardGameService implements BoardGameService {

  private final ChatClient chatClient;

  public SpringAiBoardGameService(ChatClient chatClient) {
    this.chatClient = chatClient;
  }

  @Value("classpath:/promptTemplates/systemPromptTemplate.st")
  Resource promptTemplate;

  @Override
  public Answer askQuestion(Question question, String conversationId) {
    var gameNameMatch = String.format(
        "gameTitle == '%s'",
        normalizeGameTitle(question.gameTitle()));

    String answerText = chatClient.prompt()
        .user(question.question())
        .system(systemSpec -> systemSpec
            .text(promptTemplate)
            .param("gameTitle", question.gameTitle()))
        .advisors(advisorSpec -> advisorSpec
            .param(FILTER_EXPRESSION, gameNameMatch))
        .call()
        .content();

    return new Answer(question.gameTitle(), cleanResponse(answerText));
  }

  @Override
  public Answer askQuestion(Question question,
                            Resource image,
                            String imageContentType,
                            String conversationId) {
    var gameNameMatch = String.format(
        "gameTitle == '%s'",
        normalizeGameTitle(question.gameTitle()));

    var mediaType = MimeTypeUtils.parseMimeType(imageContentType);

    String answerText = chatClient.prompt()
        .user(userSpec -> userSpec
            .text(question.question())
            .media(mediaType, image))
        .system(systemSpec -> systemSpec
            .text(promptTemplate)
            .param("gameTitle", question.gameTitle()))
        .advisors(advisorSpec -> advisorSpec
            .param(FILTER_EXPRESSION, gameNameMatch))
        .call()
        .content();

    return new Answer(question.gameTitle(), cleanResponse(answerText));
  }

  private String cleanResponse(String raw) {
    if (raw == null) {
      return "";
    }
    return raw.replaceAll("(?s)^\\x60{3}(?:json)?\\s*|\\s*\\x60{3}$", "").trim();
  }

  private String normalizeGameTitle(String in) {
    return in.toLowerCase().replace(' ', '_');
  }

}
