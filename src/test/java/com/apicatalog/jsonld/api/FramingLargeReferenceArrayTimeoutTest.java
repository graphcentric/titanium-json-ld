/*
 * Copyright 2026 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.apicatalog.jsonld.api;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.JsonLdOptions;
import com.apicatalog.jsonld.document.JsonDocument;
import com.apicatalog.jsonld.loader.DocumentLoader;
import com.apicatalog.jsonld.processor.FramingProcessor;

import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;

@EnabledIfSystemProperty(named = "titanium.perf.large", matches = "true")
class FramingLargeReferenceArrayTimeoutTest {

    private static final int ITEM_COUNT = 1_000_000;
    private static final Duration TIMEOUT = Duration.ofMinutes(1);

    @Test
    void testLargeReferenceArrayFinishesWithinOneMinute() throws JsonLdError {

        final JsonObject document = buildTestDocument(ITEM_COUNT);
        final JsonObject frame = buildTestFrame();
        final AtomicLong elapsedMillis = new AtomicLong();

        final JsonLdOptions options = new JsonLdOptions((DocumentLoader) null);

        assertTimeoutPreemptively(
                TIMEOUT,
                () -> {
                    final long startedAt = System.nanoTime();
                    final JsonObject framed = FramingProcessor.frame(
                            JsonDocument.of(document),
                            JsonDocument.of(frame),
                            options);
                    elapsedMillis.set((System.nanoTime() - startedAt) / 1_000_000L);
                    assertNotNull(framed);
                });

        System.out.println("Framing " + ITEM_COUNT + " hub-array items took: " + elapsedMillis.get() + " ms.");
    }

    private JsonObject buildTestDocument(final int itemCount) {

        final JsonArrayBuilder graph = Json.createArrayBuilder();
        final JsonArrayBuilder contains = Json.createArrayBuilder();

        for (int itemIndex = 0; itemIndex < itemCount; itemIndex++) {
            final String itemId = "http://example.com/item" + itemIndex;
            contains.add(itemId);
            graph.add(Json.createObjectBuilder()
                    .add("@id", itemId)
                    .add("@type", "Item"));
        }

        graph.add(Json.createObjectBuilder()
                .add("@id", "http://example.com/root")
                .add("@type", "Collection")
                .add("contains", contains));

        return Json.createObjectBuilder()
                .add("@context", Json.createObjectBuilder()
                        .add("@vocab", "http://example.com/vocab#")
                        .add("contains", Json.createObjectBuilder()
                                .add("@type", "@id")))
                .add("@graph", graph)
                .build();
    }

    private JsonObject buildTestFrame() {
        return Json.createObjectBuilder()
                .add("@context", Json.createObjectBuilder()
                        .add("@vocab", "http://example.com/vocab#")
                        .add("contains", Json.createObjectBuilder()
                                .add("@type", "@id")))
                .add("@type", "Collection")
                .add("contains", Json.createObjectBuilder()
                        .add("@embed", "@once")
                        .add("@type", "Item"))
                .build();
    }
}
