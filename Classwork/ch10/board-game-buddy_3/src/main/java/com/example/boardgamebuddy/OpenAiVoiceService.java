package com.example.boardgamebuddy;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

@Service
public class OpenAiVoiceService implements VoiceService {

  @Override
  public String transcribe(Resource audioFileResource) {
    throw new UnsupportedOperationException("Voice transcription is disabled when using Ollama.");
  }

  @Override
  public Resource textToSpeech(String text) {
    return new ByteArrayResource(new byte[0]);
  }

}
