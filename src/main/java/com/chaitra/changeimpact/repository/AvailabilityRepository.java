package com.chaitra.changeimpact.repository;

import com.chaitra.changeimpact.domain.AvailabilityOption;

import java.util.List;

/**
 * Source of alternative slots for a booking. The JSON implementation stands in for live supplier
 * APIs (airline shopping, hotel channel manager, restaurant reservation system...).
 */
public interface AvailabilityRepository {

    List<AvailabilityOption> findOptions(String bookingId);
}
