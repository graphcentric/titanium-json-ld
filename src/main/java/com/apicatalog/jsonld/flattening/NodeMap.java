/*
 * Copyright 2020 the original author or authors.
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
package com.apicatalog.jsonld.flattening;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import com.apicatalog.jsonld.json.JsonProvider;
import com.apicatalog.jsonld.json.JsonUtils;
import com.apicatalog.jsonld.lang.Keywords;

import jakarta.json.JsonArray;
import jakarta.json.JsonArrayBuilder;
import jakarta.json.JsonNumber;
import jakarta.json.JsonObject;
import jakarta.json.JsonString;
import jakarta.json.JsonValue;

public final class NodeMap {

    private static final int DUPLICATE_INDEX_THRESHOLD = 32;

    private final Map<String, Map<String, Map<String, JsonValue>>> index;
    private final Map<String, Map<String, Map<String, Set<JsonValue>>>> valueIndex;

    private final BlankNodeIdGenerator generator = new BlankNodeIdGenerator();

    public NodeMap() {
        this.index = new LinkedHashMap<>();
        this.index.put(Keywords.DEFAULT, new LinkedHashMap<>());
        this.valueIndex = new LinkedHashMap<>();
    }

    public void set(String graphName, String subject, String property, JsonValue value) {

        if (subject == null) {
            return;
        }

        index
            .computeIfAbsent(graphName, x -> new LinkedHashMap<>())
            .computeIfAbsent(subject, x -> new LinkedHashMap<>())
            .put(property, value);

        updateExistingValueIndex(graphName, subject, property, value);
    }

    public boolean appendUnique(String graphName, String subject, String property, JsonValue value) {

        final JsonValue current = get(graphName, subject, property);

        if (current == null) {
            set(graphName, subject, property, JsonProvider.instance().createArrayBuilder().add(value).build());
            return true;
        }

        if (current instanceof JsonArray) {

            final JsonArray array = (JsonArray) current;

            if (!hasValueIndex(graphName, subject, property)) {
                if (array.contains(value)) {
                    return false;
                }

                if (array.size() < DUPLICATE_INDEX_THRESHOLD) {
                    return appendValue(graphName, subject, property, current, value);
                }
            }

            final Set<JsonValue> values = valueIndex(graphName, subject, property);

            if (!values.add(value)) {
                return false;
            }

        } else if (Objects.equals(current, value)) {
            return false;
        }

        return appendValue(graphName, subject, property, current, value);
    }

    public JsonValue get(String graphName, String subject, String property) {

        if (index.containsKey(graphName) && index.get(graphName).containsKey(subject)) {
            return index.get(graphName).get(subject).get(property);
        }

        return null;
    }

    public Map<String, JsonValue> get(String graphName, String subject) {

        if (index.containsKey(graphName)) {
            return index.get(graphName).get(subject);
        }

        return null;
    }

    public boolean contains(String graphName, String subject) {
        return index.containsKey(graphName) && index.get(graphName).containsKey(subject);
    }

    public boolean contains(String graphName, String subject, String property) {
        return index.containsKey(graphName)
                    && index.get(graphName).containsKey(subject)
                    && index.get(graphName).get(subject).containsKey(property);
    }

    public Optional<Map<String, Map<String, JsonValue>>> get(String graphName) {
        return Optional.ofNullable(index.get(graphName));
    }

    public String createIdentifier(String name) {
        return generator.createIdentifier(name);
    }

    public String createIdentifier() {
        return generator.createIdentifier();
    }

    public Collection<String> graphs() {
        return index.keySet();
    }

    public Collection<String> subjects(String graphName) {
        return index.getOrDefault(graphName, Collections.emptyMap()).keySet();
    }

    public Collection<String> properties(String graphName, String subject) {
        return index.getOrDefault(graphName, Collections.emptyMap()).getOrDefault(subject, Collections.emptyMap()).keySet();
    }

    /**
     *
     * @see <a href="https://www.w3.org/TR/json-ld11-api/#merge-node-maps">Merge Node Maps</a>
     */
    public void merge() {

        // 1.
        final NodeMap result = new NodeMap();

        // 2.
        for (final Map.Entry<String, Map<String, Map<String, JsonValue>>> graphEntry : index.entrySet()) {

            for (final Map.Entry<String, Map<String, JsonValue>> subject : graphEntry.getValue().entrySet()) {

                // 2.1.
                if (!result.contains(Keywords.MERGED, subject.getKey())) {
                    result.set(Keywords.MERGED, subject.getKey(), Keywords.ID, JsonProvider.instance().createValue(subject.getKey()));
                }

                // 2.2.
                for (final Map.Entry<String, JsonValue> property : subject.getValue().entrySet()) {

                    // 2.2.1.
                    if (!Keywords.TYPE.equals(property.getKey())
                            && Keywords.matchForm(property.getKey())
                            ) {

                        result.set(Keywords.MERGED, subject.getKey(), property.getKey(), property.getValue());

                    } else {

                        final JsonArrayBuilder array;

                        if (result.contains(Keywords.MERGED, subject.getKey(), property.getKey())) {
                            array = JsonProvider.instance().createArrayBuilder(JsonUtils.toJsonArray(result.get(Keywords.MERGED, subject.getKey(), property.getKey())));

                        } else {
                            array = JsonProvider.instance().createArrayBuilder();
                        }

                        JsonUtils.toJsonArray(property.getValue()).forEach(array::add);

                        result.set(Keywords.MERGED, subject.getKey(), property.getKey(), array.build());
                    }

                }

            }
        }

        if (result.index.get(Keywords.MERGED) != null) {
            index.put(Keywords.MERGED, result.index.get(Keywords.MERGED));
        }
    }

    public boolean contains(String id) {
        return index.containsKey(id);
    }

    private boolean appendValue(String graphName, String subject, String property, JsonValue current, JsonValue value) {

        final MutableJsonArray updated;

        if (current instanceof MutableJsonArray) {
            updated = (MutableJsonArray) current;

        } else {
            updated = new MutableJsonArray(JsonUtils.toJsonArray(current));
            index.get(graphName).get(subject).put(property, updated);
        }

        updated.add(value);
        return true;
    }

    private Set<JsonValue> valueIndex(String graphName, String subject, String property) {
        return valueIndex
                .computeIfAbsent(graphName, x -> new LinkedHashMap<>())
                .computeIfAbsent(subject, x -> new LinkedHashMap<>())
                .computeIfAbsent(property, x -> seedValueIndex(graphName, subject, property));
    }

    private boolean hasValueIndex(String graphName, String subject, String property) {
        return Optional.ofNullable(valueIndex.get(graphName))
                .map(graph -> graph.get(subject))
                .map(properties -> properties.containsKey(property))
                .orElse(false);
    }

    private Set<JsonValue> seedValueIndex(String graphName, String subject, String property) {
        final Set<JsonValue> values = new LinkedHashSet<>();
        final JsonValue current = get(graphName, subject, property);

        if (current instanceof JsonArray) {
            final JsonArray array = (JsonArray) current;
            values.addAll(array);

        } else if (current != null) {
            values.add(current);
        }

        return values;
    }

    private void updateExistingValueIndex(String graphName, String subject, String property, JsonValue value) {

        final Map<String, Map<String, Set<JsonValue>>> graphIndex = valueIndex.get(graphName);
        if (graphIndex == null) {
            return;
        }

        final Map<String, Set<JsonValue>> subjectIndex = graphIndex.get(subject);
        if (subjectIndex == null) {
            return;
        }

        final Set<JsonValue> values = subjectIndex.get(property);
        if (values == null) {
            return;
        }

        values.clear();

        if (value instanceof JsonArray) {
            final JsonArray array = (JsonArray) value;
            values.addAll(array);

        } else if (value != null) {
            values.add(value);
        }
    }

    @Override
    public String toString() {
        return Objects.toString(index);
    }

    private static final class MutableJsonArray extends ArrayList<JsonValue> implements JsonArray {

        private static final long serialVersionUID = 1L;

        MutableJsonArray(JsonArray values) {
            super(values.size() + 1);
            addAll(values);
        }

        @Override
        public JsonObject getJsonObject(int index) {
            return (JsonObject) get(index);
        }

        @Override
        public JsonArray getJsonArray(int index) {
            return (JsonArray) get(index);
        }

        @Override
        public JsonNumber getJsonNumber(int index) {
            return (JsonNumber) get(index);
        }

        @Override
        public JsonString getJsonString(int index) {
            return (JsonString) get(index);
        }

        @Override
        public <T extends JsonValue> List<T> getValuesAs(Class<T> clazz) {
            final List<T> values = new ArrayList<>(size());

            for (final JsonValue value : this) {
                values.add(clazz.cast(value));
            }

            return values;
        }

        @Override
        public <T, K extends JsonValue> List<T> getValuesAs(Function<K, T> func) {
            final List<T> values = new ArrayList<>(size());

            for (final JsonValue value : this) {
                @SuppressWarnings("unchecked")
                final K castValue = (K) value;
                values.add(func.apply(castValue));
            }

            return values;
        }

        @Override
        public String getString(int index) {
            return getJsonString(index).getString();
        }

        @Override
        public String getString(int index, String defaultValue) {
            return index < size() && get(index) instanceof JsonString
                    ? getJsonString(index).getString()
                    : defaultValue;
        }

        @Override
        public int getInt(int index) {
            return getJsonNumber(index).intValue();
        }

        @Override
        public int getInt(int index, int defaultValue) {
            return index < size() && get(index) instanceof JsonNumber
                    ? getJsonNumber(index).intValue()
                    : defaultValue;
        }

        @Override
        public boolean getBoolean(int index) {
            return JsonValue.TRUE.equals(get(index));
        }

        @Override
        public boolean getBoolean(int index, boolean defaultValue) {
            return index < size() && (JsonValue.TRUE.equals(get(index)) || JsonValue.FALSE.equals(get(index)))
                    ? JsonValue.TRUE.equals(get(index))
                    : defaultValue;
        }

        @Override
        public boolean isNull(int index) {
            return JsonValue.NULL.equals(get(index));
        }

        @Override
        public ValueType getValueType() {
            return ValueType.ARRAY;
        }

        @Override
        public String toString() {
            return JsonProvider.instance().createArrayBuilder(this).build().toString();
        }
    }
}
