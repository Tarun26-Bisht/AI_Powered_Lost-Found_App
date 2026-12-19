const test = require("node:test");
const assert = require("node:assert/strict");
const {
  haversineDistanceKm,
  encodeGeohash,
  extractCoordinates
} = require("../src/geoUtils");

test("haversineDistanceKm accurately computes distance between two coordinates", () => {
  // Distance from (12.9716, 77.5946) to (12.9750, 77.5980) ~ 0.52 km
  const distance1 = haversineDistanceKm(12.9716, 77.5946, 12.9750, 77.5980);
  assert.ok(distance1 > 0.45 && distance1 < 0.60, `Expected ~0.52 km, got ${distance1}`);

  // Same point should be 0 distance
  assert.equal(haversineDistanceKm(12.9716, 77.5946, 12.9716, 77.5946), 0);

  // Distant cities: Bangalore (12.9716, 77.5946) to Mumbai (19.0760, 72.8777) ~ 840 km
  const bangaloreToMumbai = haversineDistanceKm(12.9716, 77.5946, 19.0760, 72.8777);
  assert.ok(bangaloreToMumbai > 800 && bangaloreToMumbai < 900);
});

test("locations correctly classify within and outside 2 km radius", () => {
  const centerLat = 12.9716;
  const centerLon = 77.5946;

  // Point ~1.2 km away
  const pointInside = { lat: 12.9800, lon: 77.6000 };
  const distInside = haversineDistanceKm(centerLat, centerLon, pointInside.lat, pointInside.lon);
  assert.ok(distInside <= 2.0, `Expected <= 2km, was ${distInside}`);

  // Point ~3.5 km away
  const pointOutside = { lat: 13.0000, lon: 77.6100 };
  const distOutside = haversineDistanceKm(centerLat, centerLon, pointOutside.lat, pointOutside.lon);
  assert.ok(distOutside > 2.0, `Expected > 2km, was ${distOutside}`);
});

test("haversineDistanceKm safely handles invalid coordinates", () => {
  assert.equal(haversineDistanceKm(null, 77.5, 12.9, 77.6), Infinity);
  assert.equal(haversineDistanceKm(12.9, undefined, 12.9, 77.6), Infinity);
  assert.equal(haversineDistanceKm(NaN, 77.5, 12.9, 77.6), Infinity);
});

test("encodeGeohash produces expected precision strings", () => {
  const hash5 = encodeGeohash(12.9716, 77.5946, 5);
  const hash6 = encodeGeohash(12.9716, 77.5946, 6);
  assert.equal(hash5.length, 5);
  assert.equal(hash6.length, 6);
  assert.ok(hash6.startsWith(hash5));
});

test("extractCoordinates parses approximate location strings", () => {
  const parsed1 = extractCoordinates("Library, Campus · 12.972, 77.595 (approx.)");
  assert.ok(parsed1);
  assert.equal(parsed1.latitude, 12.972);
  assert.equal(parsed1.longitude, 77.595);

  const parsed2 = extractCoordinates("-33.868, 151.209");
  assert.ok(parsed2);
  assert.equal(parsed2.latitude, -33.868);
  assert.equal(parsed2.longitude, 151.209);

  // Text without coordinates returns null
  assert.equal(extractCoordinates("Central Train Station near Platform 3"), null);
  assert.equal(extractCoordinates(""), null);
  assert.equal(extractCoordinates(null), null);
});
