package com.example.lostfoundai;

public final class PhoneNumberHelper {

    private PhoneNumberHelper() {
    }

    public static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim().replaceAll("[\\s().-]", "");
        if (normalized.matches("^\\+[1-9][0-9]{7,14}$")
                || normalized.matches("^[0-9]{7,15}$")) {
            return normalized;
        }
        return null;
    }

    public static boolean isInternational(String value) {
        String normalized = normalize(value);
        return normalized != null && normalized.startsWith("+");
    }
}
