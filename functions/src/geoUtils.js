// Geospatial utility functions for LostFoundAI nearby notifications

const EARTH_RADIUS_KM = 6371.0;

/**
 * Calculates great-circle distance between two points in kilometers using the Haversine formula.
 */
function haversineDistanceKm(lat1, lon1, lat2, lon2) {
  if (
    typeof lat1 !== "number" || typeof lon1 !== "number"
    || typeof lat2 !== "number" || typeof lon2 !== "number"
    || Number.isNaN(lat1) || Number.isNaN(lon1)
    || Number.isNaN(lat2) || Number.isNaN(lon2)
  ) {
    return Infinity;
  }

  const toRad = (angle) => (angle * Math.PI) / 180.0;
  const dLat = toRad(lat2 - lat1);
  const dLon = toRad(lon2 - lon1);
  const rLat1 = toRad(lat1);
  const rLat2 = toRad(lat2);

  const a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
    + Math.cos(rLat1) * Math.cos(rLat2)
    * Math.sin(dLon / 2) * Math.sin(dLon / 2);

  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
  return EARTH_RADIUS_KM * c;
}

/**
 * Base32 character set for Geohash
 */
const B32 = "0123456789bcdefghjkmnpqrstuvwxyz";

/**
 * Encodes latitude and longitude to a geohash string of specified precision.
 */
function encodeGeohash(latitude, longitude, precision = 6) {
  if (
    typeof latitude !== "number" || typeof longitude !== "number"
    || Number.isNaN(latitude) || Number.isNaN(longitude)
  ) {
    return "";
  }

  let latMin = -90.0;
  let latMax = 90.0;
  let lonMin = -180.0;
  let lonMax = 180.0;

  let geohash = "";
  let isEven = true;
  let bit = 0;
  let ch = 0;

  while (geohash.length < precision) {
    if (isEven) {
      const mid = (lonMin + lonMax) / 2;
      if (longitude >= mid) {
        ch |= 1 << (4 - bit);
        lonMin = mid;
      } else {
        lonMax = mid;
      }
    } else {
      const mid = (latMin + latMax) / 2;
      if (latitude >= mid) {
        ch |= 1 << (4 - bit);
        latMin = mid;
      } else {
        latMax = mid;
      }
    }

    isEven = !isEven;
    if (bit < 4) {
      bit++;
    } else {
      geohash += B32[ch];
      bit = 0;
      ch = 0;
    }
  }

  return geohash;
}

/**
 * Extracts approximate coordinates from location text string if present.
 * Looks for pattern like "12.971, 77.594 (approx.)" or "-12.345, 67.890"
 */
function extractCoordinates(locationText) {
  if (!locationText || typeof locationText !== "string") {
    return null;
  }
  const match = /(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)/.exec(locationText);
  if (!match) {
    return null;
  }
  const lat = parseFloat(match[1]);
  const lon = parseFloat(match[2]);
  if (lat >= -90 && lat <= 90 && lon >= -180 && lon <= 180) {
    return { latitude: lat, longitude: lon };
  }
  return null;
}

module.exports = {
  EARTH_RADIUS_KM,
  haversineDistanceKm,
  encodeGeohash,
  extractCoordinates
};
