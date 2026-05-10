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
import static org.junit.jupiter.api.Assertions.assertTimeout;

import java.time.Duration;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.apicatalog.jsonld.JsonLdError;
import com.apicatalog.jsonld.JsonLdOptions;
import com.apicatalog.jsonld.document.JsonDocument;
import com.apicatalog.jsonld.loader.DocumentLoader;
import com.apicatalog.jsonld.processor.FramingProcessor;

import jakarta.json.Json;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonObject;
import jakarta.json.JsonObjectBuilder;

class FramingReferenceArrayPerformanceTest {

    @ParameterizedTest(name = "{0} items")
    @MethodSource("data")
    void testFramingReferenceArrays(int itemCount, Duration timeout) throws JsonLdError {

        final JsonObject document = buildTestDocument(itemCount);
        final JsonObject frame = buildTestFrame();

        assertTimeout(
                timeout,
                () -> {
                    final long executionTime = measureFramingPerformance(document, frame);
                    System.out.println("Framing " + itemCount + " shared-reference items took: " + executionTime + " ms.");
                });
    }

    static final Collection<Object[]> data() {
        return List.of(
                new Object[] { 1_000, Duration.ofSeconds(2) },
                new Object[] { 10_000, Duration.ofSeconds(5) });
    }

    private long measureFramingPerformance(final JsonObject document, final JsonObject frame) throws JsonLdError {

        final long startTime = System.currentTimeMillis();

        final JsonObject framed = FramingProcessor.frame(
                JsonDocument.of(document),
                JsonDocument.of(frame),
                new JsonLdOptions((DocumentLoader) null));

        final long endTime = System.currentTimeMillis();

        assertNotNull(framed);

        return endTime - startTime;
    }

    private JsonObject buildTestDocument(final int itemCount) {

        final JsonArrayBuilder graph = Json.createArrayBuilder();
        final int sharedTagCount = 100;
        final int tagsPerItem = 12;

        for (int tagIndex = 0; tagIndex < sharedTagCount; tagIndex++) {
            graph.add(Json.createObjectBuilder()
                    .add("@id", "http://example.com/tag" + tagIndex)
                    .add("@type", "Tag"));
        }

        for (int itemIndex = 0; itemIndex < itemCount; itemIndex++) {

            final JsonArrayBuilder tags = Json.createArrayBuilder();

            for (int tagOffset = 0; tagOffset < tagsPerItem; tagOffset++) {
                tags.add("http://example.com/tag" + ((itemIndex + tagOffset) % sharedTagCount));
            }

            final JsonObjectBuilder item = Json.createObjectBuilder()
                    .add("@id", "http://example.com/item" + itemIndex)
                    .add("@type", "Item")
                    .add("tags", tags);

            if (itemIndex > 0) {
                item.add("related", "http://example.com/item" + (itemIndex - 1));
            }

            if (itemIndex + 1 < itemCount) {
                item.add("next", "http://example.com/item" + (itemIndex + 1));
            }

            graph.add(item);
        }

        return Json.createObjectBuilder()
                .add("@context", Json.createObjectBuilder()
                        .add("@vocab", "http://example.com/vocab#"))
                .add("@graph", graph)
                .build();
    }

    private JsonObject buildTestFrame() {
        return Json.createObjectBuilder()
                .add("@context", Json.createObjectBuilder()
                        .add("@vocab", "http://example.com/vocab#"))
                .add("@type", "Item")
                .add("tags", Json.createObjectBuilder()
                        .add("@embed", "@once")
                        .add("@type", "Tag"))
                .add("related", Json.createObjectBuilder()
                        .add("@embed", "@once")
                        .add("@type", "Item"))
                .add("next", Json.createObjectBuilder()
                        .add("@embed", "@once")
                        .add("@type", "Item"))
                .build();
    }
}
