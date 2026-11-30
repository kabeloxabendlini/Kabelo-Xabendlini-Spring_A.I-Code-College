package com.example.gamerulesloader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.function.context.FunctionCatalog;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.messaging.Message;

import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

@SpringBootApplication
public class GameRulesLoaderApplication {

    private static final Logger LOGGER =
        LoggerFactory.getLogger(GameRulesLoaderApplication.class);

    public static void main(String[] args) {
        SpringApplication.run(GameRulesLoaderApplication.class, args);
    }

    @Bean
    ApplicationRunner go(FunctionCatalog catalog) {
        return args -> {
            LOGGER.info(
                "Functions registered in catalog: {}",
                catalog.getNames(null));

            for (String functionName : List.of(
                    "fileSupplier",
                    "documentReader",
                    "splitter",
                    "titleDeterminer",
                    "vectorStoreConsumer")) {

                Object function = catalog.lookup(functionName);

                LOGGER.info(
                    "Function lookup [{}]: {}",
                    functionName,
                    function == null
                        ? "NOT FOUND"
                        : function.getClass().getName());
            }

            LOGGER.info("Looking up the composed file-processing function.");

            Runnable composedFunction = catalog.lookup(null);

            if (composedFunction == null) {
                throw new IllegalStateException(
                    "Could not locate the composed file-processing function.");
            }

            LOGGER.info("Starting the file-processing function.");
            composedFunction.run();
        };
    }

    @Bean
    Function<Flux<Message<?>>, Flux<Document>> documentReader() {
        return messageFlux -> messageFlux
            .map(message -> {
                byte[] fileBytes = (byte[]) message.getPayload();

                return new TikaDocumentReader(
                    new ByteArrayResource(fileBytes))
                    .get()
                    .getFirst();
            })
            .subscribeOn(Schedulers.boundedElastic());
    }

    @Bean
    Function<Flux<Document>, Flux<List<Document>>> splitter() {
        var splitter = new TokenTextSplitter();

        return documentFlux ->
            documentFlux
                .map(incoming -> splitter.apply(List.of(incoming)))
                .subscribeOn(Schedulers.boundedElastic());
    }

    @Value("classpath:/promptTemplates/nameOfTheGame.st")
    Resource nameOfTheGameTemplateResource;

    @Bean
    Function<Flux<List<Document>>, Flux<List<Document>>>
        titleDeterminer(ChatClient.Builder chatClientBuilder) {

        var chatClient = chatClientBuilder.build();

        return documentListFlux -> documentListFlux
            .doOnSubscribe(subscription ->
                LOGGER.info("TITLE DETERMINER: Subscribed."))
            .doOnCancel(() ->
                LOGGER.warn("TITLE DETERMINER: Pipeline cancelled."))
            .doOnComplete(() ->
                LOGGER.info("TITLE DETERMINER: Pipeline completed."))
            .doOnError(error ->
                LOGGER.error(
                    "TITLE DETERMINER: Pipeline failed.",
                    error))
            .map(documents -> {
                if (!documents.isEmpty()) {
                    var firstDocument = documents.getFirst();

                    LOGGER.info(
                        "First document chunk contains {} characters and {} words.",
                        firstDocument.getText().length(),
                        firstDocument.getText().split("\\s+").length);

                    try {
                        Files.writeString(
                            Path.of("C:\\temp\\first-chunk.txt"),
                            firstDocument.getText());

                        LOGGER.info(
                            "Saved first document chunk to C:\\temp\\first-chunk.txt");
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }

                    var rawTitle = chatClient.prompt()
                        .user(userSpec -> userSpec
                            .text(nameOfTheGameTemplateResource)
                            .param(
                                "document",
                                firstDocument.getText()
                                    .lines()
                                    .findFirst()
                                    .orElse("")))
                        .call()
                        .content();

                    var gameTitle = new GameTitle(
                        Objects.requireNonNull(rawTitle).trim());

                    if (gameTitle.title().equalsIgnoreCase("UNKNOWN")) {

                        LOGGER.warn(
                            "Unable to determine the name of a game; " +
                            "not adding to vector store.");

                        documents = Collections.emptyList();
                        return documents;
                    }

                    LOGGER.info(
                        "Determined game title to be {}",
                        gameTitle.title());

                    documents = documents.stream().peek(document ->
                        document.getMetadata()
                            .put(
                                "gameTitle",
                                gameTitle.getNormalizedTitle())
                    ).toList();
                }

                return documents;
            });
    }

    @Bean
    Consumer<Flux<List<Document>>> vectorStoreConsumer(
        VectorStore vectorStore) {

        return documentFlux -> documentFlux
            .doOnNext(documents -> {
                if (!documents.isEmpty()) {
                    var docCount = documents.size();

                    LOGGER.info(
                        "Writing {} documents to vector store.",
                        docCount);

                    vectorStore.accept(documents);

                    LOGGER.info(
                        "{} documents have been written to vector store.",
                        docCount);
                }
            })
            .subscribe();
    }
}
