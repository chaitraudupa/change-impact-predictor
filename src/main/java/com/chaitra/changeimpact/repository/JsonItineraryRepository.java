package com.chaitra.changeimpact.repository;

import com.chaitra.changeimpact.domain.Itinerary;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;

@Repository
public class JsonItineraryRepository implements ItineraryRepository {

    private final List<Itinerary> itineraries;

    public JsonItineraryRepository(ObjectMapper objectMapper,
                                   @Value("${impact.data.itineraries}") Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            this.itineraries = List.copyOf(objectMapper.readValue(in, new TypeReference<List<Itinerary>>() { }));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load itineraries from " + resource, e);
        }
    }

    @Override
    public List<Itinerary> findAll() {
        return itineraries;
    }

    @Override
    public Optional<Itinerary> findById(String id) {
        return itineraries.stream().filter(i -> i.id().equals(id)).findFirst();
    }
}
