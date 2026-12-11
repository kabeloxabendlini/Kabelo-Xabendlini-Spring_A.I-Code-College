package com.example.boardgamebuddy;

import org.springframework.stereotype.Service;

@Service
public class SpringAiImageService implements ImageService {

  @Override
  public String generateImageForUrl(String instructions) {
    throw new UnsupportedOperationException("Image generation is disabled when using Ollama.");
  }

  @Override
  public byte[] generateImageForImageBytes(String instructions) {
    throw new UnsupportedOperationException("Image generation is disabled when using Ollama.");
  }
}
