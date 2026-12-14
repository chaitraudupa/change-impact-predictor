package com.chaitra.changeimpact.repository;

import com.chaitra.changeimpact.domain.Itinerary;

import java.util.List;
import java.util.Optional;

/** Source of trips. The JSON implementation stands in for a booking platform or trip database. */
public interface ItineraryRepository {

    List<Itinerary> findAll();

    Optional<Itinerary> findById(String id);
}
