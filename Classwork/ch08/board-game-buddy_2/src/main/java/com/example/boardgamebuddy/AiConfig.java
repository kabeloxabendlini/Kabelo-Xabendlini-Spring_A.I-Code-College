package com.example.boardgamebuddy;

import com.example.boardgamebuddy.gamedata.Game;
import com.example.boardgamebuddy.gamedata.GameComplexity;
import com.example.boardgamebuddy.gamedata.GameComplexityRequest;
import com.example.boardgamebuddy.gamedata.GameComplexityResponse;
import com.example.boardgamebuddy.gamedata.GameRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.ollama.OllamaEmbeddingModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.ai.reader.TextReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Description;
import org.springframework.core.io.Resource;

import java.util.function.Function;

@Configuration
public class AiConfig {

  private static final Logger LOGGER = LoggerFactory.getLogger(AiConfig.class);

  @Bean
  VectorStore vectorStore(
      OllamaEmbeddingModel embeddingModel,
      @Value("classpath:/gameRules/burger_battle.txt") Resource burgerBattleRules) {
    SimpleVectorStore vectorStore = SimpleVectorStore.builder(embeddingModel).build();
    TextReader reader = new TextReader(burgerBattleRules);
    reader.getCustomMetadata().put("gameTitle", "burger_battle");
    var documents = new TokenTextSplitter().apply(reader.get());
    vectorStore.add(documents);
    LOGGER.info("Loaded {} rule chunks for Burger Battle into SimpleVectorStore", documents.size());
    return vectorStore;
  }

  @Bean
  ChatClient chatClient(OpenAiChatModel chatModel, VectorStore vectorStore) {
    return ChatClient.builder(chatModel)
        .defaultAdvisors(QuestionAnswerAdvisor.builder(vectorStore).build())
        .build();
  }

  @Description("Returns a game's complexity/difficulty " +
      "given the game's title/name.")
  Function<GameComplexityRequest, GameComplexityResponse>
      gameComplexityFunction(GameRepository gameRepository) {

    return gameDataRequest -> {
      var gameSlug = gameDataRequest.title()
          .toLowerCase()
          .replace(" ", "_"); 

      LOGGER.info("Getting complexity for {} ({})",
          gameDataRequest.title(), gameSlug);

      var gameOpt = gameRepository.findBySlug(gameSlug); 

      var game = gameOpt.orElseGet(() -> {
        LOGGER.warn("Game not found: {}", gameSlug);
        return new Game(
            null,
            gameSlug,
            gameDataRequest.title(),
            GameComplexity.UNKNOWN.getValue());
      }); 

      return new GameComplexityResponse(
          game.title(), game.complexityEnum());   
    };

  }

}
