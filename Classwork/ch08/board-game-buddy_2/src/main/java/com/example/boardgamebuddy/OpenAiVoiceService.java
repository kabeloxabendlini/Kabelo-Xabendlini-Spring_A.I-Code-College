package com.example.boardgamebuddy;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeTypeUtils;

@Service
public class OpenAiVoiceService implements VoiceService {

  private final ChatClient transcriptionClient;

  public OpenAiVoiceService(OpenAiChatModel chatModel) {
    this.transcriptionClient = ChatClient.builder(chatModel).build();
  }

  @Override
  public String transcribe(Resource audioFileResource) {
    return transcriptionClient.prompt()
        .user(u -> u
            .text("Transcribe this audio file word-for-word. Output ONLY the exact spoken question.")
            .media(MimeTypeUtils.parseMimeType("audio/mp3"), audioFileResource))
        .call()
        .content();
  }

  @Override
  public Resource textToSpeech(String text) {
    throw new UnsupportedOperationException("Text-to-speech requires OpenAI SpeechModel.");
  }

}
