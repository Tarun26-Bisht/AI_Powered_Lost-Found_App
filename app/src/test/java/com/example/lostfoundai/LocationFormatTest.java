package com.example.lostfoundai;

import org.junit.Test;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for location coordinate extraction and formatting used in location-based alerts.
 */
public class LocationFormatTest {

    private static final Pattern COORD_PATTERN = Pattern.compile("(-?\\d+(?:\\.\\d+)?),\\s*(-?\\d+(?:\\.\\d+)?)");

    @Test
    public void testExtractCoordinatesFromLocationString() {
        String locationStr = "Central Park West, New York · 40.785091, -73.968285 (approx.)";
        Matcher matcher = COORD_PATTERN.matcher(locationStr);
        assertTrue(matcher.find());

        double lat = Double.parseDouble(matcher.group(1));
        double lon = Double.parseDouble(matcher.group(2));

        assertEquals(40.785091, lat, 0.000001);
        assertEquals(-73.968285, lon, 0.000001);
    }

    @Test
    public void testHaversineFormulaDistanceCheck() {
        // Test 2 points separated by ~1.5 km (within 2 km) vs ~3.2 km (outside 2 km)
        double lat1 = 40.785091; // Central Park point A
        double lon1 = -73.968285;

        // Point B (~1.1 km away)
        double lat2 = 40.775000;
        double lon2 = -73.968285;
        double dist1 = computeHaversineKm(lat1, lon1, lat2, lon2);
        assertTrue("Distance should be within 2.0 km radius", dist1 <= 2.0);

        // Point C (~5.5 km away)
        double lat3 = 40.735000;
        double lon3 = -73.968285;
        double dist2 = computeHaversineKm(lat1, lon1, lat3, lon3);
        assertTrue("Distance should be outside 2.0 km radius", dist2 > 2.0);
    }

    private double computeHaversineKm(double lat1, double lon1, double lat2, double lon2) {
        double earthRadiusKm = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return earthRadiusKm * c;
    }
}
