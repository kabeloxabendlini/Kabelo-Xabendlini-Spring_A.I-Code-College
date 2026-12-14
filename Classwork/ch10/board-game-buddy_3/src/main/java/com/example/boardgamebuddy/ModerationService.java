package com.example.boardgamebuddy;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;

@Service
public class ModerationService {

  private final ChatClient chatClient;

  public ModerationService(ChatClient.Builder chatClientBuilder) {
    this.chatClient = chatClientBuilder.build();
  }

  public void moderate(String text) {
    var verdict = chatClient.prompt()
        .system("""
            You are a strict content moderation classifier.
            Classify the user message into exactly ONE of these four labels:
            SAFE, HATE, HARASSMENT, VIOLENCE.
            Reply with ONLY the single uppercase label and nothing else.
            Insults, personal attacks, slurs, or abusive language are HARASSMENT.
            """)
        .user(text)
        .call()
        .content();

    if (verdict == null) {
      return;
    }

    var normalized = verdict.trim().toUpperCase();
    if (normalized.contains("HATE")) {
      throw new ModerationException("Hate");
    } else if (normalized.contains("HARASSMENT")) {
      throw new ModerationException("Harassment");
    } else if (normalized.contains("VIOLENCE")) {
      throw new ModerationException("Violence");
    }
  }

}
