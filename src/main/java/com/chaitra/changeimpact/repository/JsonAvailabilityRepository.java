package com.chaitra.changeimpact.repository;

import com.chaitra.changeimpact.domain.AvailabilityOption;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Repository
public class JsonAvailabilityRepository implements AvailabilityRepository {

    private final Map<String, List<AvailabilityOption>> optionsByBooking;

    public JsonAvailabilityRepository(ObjectMapper objectMapper,
                                      @Value("${impact.data.availability}") Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            List<AvailabilityOption> all = objectMapper.readValue(in, new TypeReference<List<AvailabilityOption>>() { });
            this.optionsByBooking = all.stream()
                    .sorted(Comparator.comparing(AvailabilityOption::start).thenComparing(AvailabilityOption::id))
                    .collect(Collectors.groupingBy(AvailabilityOption::bookingId, Collectors.toUnmodifiableList()));
        } catch (IOException e) {
            throw new UncheckedIOException("Could not load availability from " + resource, e);
        }
    }

    @Override
    public List<AvailabilityOption> findOptions(String bookingId) {
        return optionsByBooking.getOrDefault(bookingId, List.of());
    }
}
