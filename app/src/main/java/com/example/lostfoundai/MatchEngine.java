package com.example.lostfoundai;

import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

public final class MatchEngine {

    private static final long DAY_MILLIS = 24L * 60L * 60L * 1000L;
    private static final Map<String, String> SYNONYM_MAP = new HashMap<>();

    static {
        registerSynonyms("_syn_power_charger", "charger", "adapter", "powerbrick", "cord", "cable", "wire");
        registerSynonyms("_syn_audio_earphones", "earphone", "earphones", "headphone", "headphones", "airpod", "airpods", "earbud", "earbuds", "headset");
        registerSynonyms("_syn_phone", "phone", "mobile", "smartphone", "iphone", "android", "cellphone");
        registerSynonyms("_syn_laptop", "laptop", "notebook", "macbook", "chromebook", "computer");
        registerSynonyms("_syn_bag_wallet", "backpack", "bag", "rucksack", "knapsack", "handbag", "purse", "wallet", "cardholder", "pouch");
        registerSynonyms("_syn_eyewear", "glasses", "spectacles", "specs", "sunglasses", "shades", "eyewear");
        registerSynonyms("_syn_watch", "watch", "smartwatch", "timepiece", "iwatch");
        registerSynonyms("_syn_keys", "key", "keys", "keychain", "keyring", "fob");
        registerSynonyms("_syn_bottle", "bottle", "flask", "sipper", "thermos");
        registerSynonyms("_syn_document", "id", "card", "identity", "license", "passport");
    }

    private static void registerSynonyms(String canonicalGroup, String... words) {
        for (String word : words) {
            SYNONYM_MAP.put(word.toLowerCase(Locale.ROOT), canonicalGroup);
        }
    }

    private MatchEngine() {
    }

    public static Result compare(Map<String, ?> first, Map<String, ?> second) {
        List<String> reasons = new ArrayList<>();

        double name = textSimilarity(value(first, "itemName"), value(second, "itemName"));
        double description = textSimilarity(
                value(first, "description"),
                value(second, "description")
        );
        double category = exactSimilarity(
                value(first, "category"),
                value(second, "category")
        );
        double location = textSimilarity(
                value(first, "location"),
                value(second, "location")
        );
        double date = dateSimilarity(value(first, "date"), value(second, "date"));
        String firstColor = value(first, "color").trim();
        String secondColor = value(second, "color").trim();

        double score = name * 0.35
                + category * 0.20
                + description * 0.20
                + location * 0.15
                + date * 0.10;

        if (!firstColor.isEmpty() && !secondColor.isEmpty()) {
            double color = textSimilarity(firstColor, secondColor);
            score = score * 0.90 + color * 0.10;
            if (color >= 0.6) {
                reasons.add("similar color");
            }
        }

        if (name >= 0.3) {
            reasons.add("similar item name");
        }
        if (category > 0) {
            reasons.add("matching category");
        }
        if (description >= 0.2) {
            reasons.add("description overlap");
        }
        if (location >= 0.3) {
            reasons.add("similar location text");
        }
        if (date >= 0.6) {
            reasons.add("reported around the same date");
        }

        return new Result((int) Math.round(score * 100), reasons);
    }

    private static double textSimilarity(String first, String second) {
        Set<String> firstTokens = tokens(first);
        Set<String> secondTokens = tokens(second);
        if (firstTokens.isEmpty() || secondTokens.isEmpty()) {
            return 0;
        }

        Set<String> firstExpanded = expandSynonyms(firstTokens);
        Set<String> secondExpanded = expandSynonyms(secondTokens);

        double matches = 0.0;
        Set<String> matchedSecond = new HashSet<>();

        for (String t1 : firstExpanded) {
            if (secondExpanded.contains(t1)) {
                matches += 1.0;
                matchedSecond.add(t1);
            } else {
                for (String t2 : secondExpanded) {
                    if (!matchedSecond.contains(t2) && isFuzzyOrSubMatch(t1, t2)) {
                        matches += 0.8;
                        matchedSecond.add(t2);
                        break;
                    }
                }
            }
        }

        double totalUnique = firstExpanded.size() + secondExpanded.size() - matches;
        return totalUnique <= 0 ? 0 : Math.min(1.0, Math.max(0.0, matches / totalUnique));
    }

    private static Set<String> expandSynonyms(Set<String> rawTokens) {
        Set<String> expanded = new HashSet<>(rawTokens);
        for (String token : rawTokens) {
            String stemmed = stem(token);
            expanded.add(stemmed);
            String group = SYNONYM_MAP.get(token);
            if (group != null) {
                expanded.add(group);
            }
            String stemmedGroup = SYNONYM_MAP.get(stemmed);
            if (stemmedGroup != null) {
                expanded.add(stemmedGroup);
            }
        }
        return expanded;
    }

    private static String stem(String word) {
        if (word.length() > 3 && word.endsWith("s") && !word.endsWith("ss")) {
            return word.substring(0, word.length() - 1);
        }
        return word;
    }

    private static boolean isFuzzyOrSubMatch(String s1, String s2) {
        if (s1.startsWith("_syn_") || s2.startsWith("_syn_")) {
            return false;
        }
        int l1 = s1.length();
        int l2 = s2.length();
        if (l1 >= 6 && l2 >= 6) {
            if (l1 == l2 && s1.substring(0, l1 - 1).equals(s2.substring(0, l2 - 1))) {
                return false;
            }
            if (s1.contains(s2) || s2.contains(s1)) {
                return true;
            }
            if (Math.abs(l1 - l2) <= 1 && levenshtein(s1, s2) <= 1) {
                return true;
            }
        }
        return false;
    }

    private static int levenshtein(String a, String b) {
        int[] costs = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            costs[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            costs[0] = i;
            int nw = i - 1;
            for (int j = 1; j <= b.length(); j++) {
                int cj = Math.min(
                        1 + Math.min(costs[j], costs[j - 1]),
                        a.charAt(i - 1) == b.charAt(j - 1) ? nw : nw + 1
                );
                nw = costs[j];
                costs[j] = cj;
            }
        }
        return costs[b.length()];
    }

    private static double exactSimilarity(String first, String second) {
        if (first.trim().isEmpty() || second.trim().isEmpty()) {
            return 0;
        }
        return first.trim().equalsIgnoreCase(second.trim()) ? 1 : 0;
    }

    private static double dateSimilarity(String first, String second) {
        Date firstDate = parseDate(first);
        Date secondDate = parseDate(second);
        if (firstDate == null || secondDate == null) {
            return 0;
        }

        long daysApart = Math.abs(firstDate.getTime() - secondDate.getTime())
                / DAY_MILLIS;
        if (daysApart <= 7) {
            return 1;
        }
        if (daysApart <= 30) {
            return 0.5;
        }
        return 0;
    }

    private static Date parseDate(String value) {
        if (value.trim().isEmpty()) {
            return null;
        }

        SimpleDateFormat format = new SimpleDateFormat("d/M/yyyy", Locale.ROOT);
        format.setLenient(false);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        ParsePosition position = new ParsePosition(0);
        Date parsed = format.parse(value.trim(), position);
        return parsed != null && position.getIndex() == value.trim().length()
                ? parsed
                : null;
    }

    private static Set<String> tokens(String value) {
        Set<String> tokens = new HashSet<>();
        StringBuilder token = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char character = Character.toLowerCase(value.charAt(i));
            if (Character.isLetterOrDigit(character)) {
                token.append(character);
            } else if (token.length() > 0) {
                tokens.add(token.toString());
                token.setLength(0);
            }
        }
        if (token.length() > 0) {
            tokens.add(token.toString());
        }
        return tokens;
    }

    private static String value(Map<String, ?> values, String field) {
        Object value = values.get(field);
        return value instanceof String ? (String) value : "";
    }

    public static final class Result {
        private final int scorePercent;
        private final List<String> reasons;

        Result(int scorePercent, List<String> reasons) {
            this.scorePercent = scorePercent;
            this.reasons = reasons;
        }

        public int getScorePercent() {
            return scorePercent;
        }

        public List<String> getReasons() {
            return new ArrayList<>(reasons);
        }
    }
}
