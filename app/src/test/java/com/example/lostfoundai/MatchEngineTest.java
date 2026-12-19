package com.example.lostfoundai;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit tests for MatchEngine covering all 10 required matching scenarios:
 * 1. Exact matching lost and found item descriptions.
 * 2. Similar descriptions with different wording.
 * 3. Matching category.
 * 4. Matching item colour.
 * 5. Matching location.
 * 6. Different dates (close, medium, distant).
 * 7. Completely unrelated item descriptions.
 * 8. Missing or null attributes.
 * 9. Empty descriptions.
 * 10. Correct handling of weighted matching scores.
 */
public class MatchEngineTest {

    // 1. Exact matching lost and found item descriptions
    @Test
    public void testExactMatchingDescriptions() {
        Map<String, Object> lost = report(
                "MacBook Pro 14",
                "Electronics",
                "Silver Apple laptop with a sticker on the back",
                "Library 2nd floor",
                "10/5/2026"
        );
        Map<String, Object> found = report(
                "MacBook Pro 14",
                "Electronics",
                "Silver Apple laptop with a sticker on the back",
                "Library 2nd floor",
                "10/5/2026"
        );

        MatchEngine.Result result = MatchEngine.compare(lost, found);

        assertEquals(100, result.getScorePercent());
        assertTrue(result.getReasons().contains("description overlap"));
        assertTrue(result.getReasons().contains("similar item name"));
        assertTrue(result.getReasons().contains("matching category"));
    }

    // 2. Similar descriptions with different wording
    @Test
    public void testSimilarDescriptionsWithDifferentWording() {
        Map<String, Object> lost = report(
                "Leather Wallet",
                "Accessories",
                "Brown genuine leather bifold wallet with bank cards and driving license",
                "Central Mall Food Court",
                "10/5/2026"
        );
        Map<String, Object> found = report(
                "Leather Wallet",
                "Accessories",
                "Found brown leather wallet with student id cards and cash",
                "Central Mall Food Court",
                "10/5/2026"
        );

        MatchEngine.Result result = MatchEngine.compare(lost, found);

        assertTrue(result.getScorePercent() >= 70);
        assertTrue(result.getReasons().contains("description overlap"));
    }

    // 3. Matching category vs different category
    @Test
    public void testMatchingCategoryImpact() {
        Map<String, Object> lost = report("Keys", "Keys", "Keychain", "Park", "1/1/2026");
        Map<String, Object> foundSame = report("Keys", "Keys", "Keychain", "Park", "1/1/2026");
        Map<String, Object> foundDiff = report("Keys", "Electronics", "Keychain", "Park", "1/1/2026");

        MatchEngine.Result sameResult = MatchEngine.compare(lost, foundSame);
        MatchEngine.Result diffResult = MatchEngine.compare(lost, foundDiff);

        assertTrue(sameResult.getScorePercent() > diffResult.getScorePercent());
        assertEquals(20, sameResult.getScorePercent() - diffResult.getScorePercent());
        assertTrue(sameResult.getReasons().contains("matching category"));
        assertFalse(diffResult.getReasons().contains("matching category"));
    }

    // 4. Matching item colour
    @Test
    public void testMatchingItemColor() {
        Map<String, Object> lost = report("Purse", "Bag", "Small purse", "Station", "5/8/2026");
        Map<String, Object> found = report("Purse", "Bag", "Small purse", "Station", "5/8/2026");

        int baseScore = MatchEngine.compare(lost, found).getScorePercent();

        lost.put("color", "red");
        found.put("color", "red");
        MatchEngine.Result matchingColorResult = MatchEngine.compare(lost, found);

        assertTrue(matchingColorResult.getReasons().contains("similar color"));

        found.put("color", "blue");
        MatchEngine.Result diffColorResult = MatchEngine.compare(lost, found);

        assertTrue(diffColorResult.getScorePercent() < matchingColorResult.getScorePercent());
        assertFalse(diffColorResult.getReasons().contains("similar color"));
    }

    // 5. Matching location
    @Test
    public void testMatchingLocation() {
        Map<String, Object> lost = report("Water Bottle", "Other", "Blue flask", "Science Building Room 302", "1/5/2026");
        Map<String, Object> foundSame = report("Water Bottle", "Other", "Blue flask", "Science Building Room 302", "1/5/2026");
        Map<String, Object> foundDiff = report("Water Bottle", "Other", "Blue flask", "Sports Complex Gymnasium", "1/5/2026");

        MatchEngine.Result sameLoc = MatchEngine.compare(lost, foundSame);
        MatchEngine.Result diffLoc = MatchEngine.compare(lost, foundDiff);

        assertTrue(sameLoc.getScorePercent() > diffLoc.getScorePercent());
        assertTrue(sameLoc.getReasons().contains("similar location text"));
        assertFalse(diffLoc.getReasons().contains("similar location text"));
    }

    // 6. Different dates (close <=7 days, medium <=30 days, distant >30 days)
    @Test
    public void testDifferentDateScenarios() {
        Map<String, Object> base = report("Notebook", "Books", "Spiral notebook", "Desk", "1/5/2026");

        Map<String, Object> sameWeek = report("Notebook", "Books", "Spiral notebook", "Desk", "6/5/2026"); // 5 days apart
        Map<String, Object> sameMonth = report("Notebook", "Books", "Spiral notebook", "Desk", "25/5/2026"); // 24 days apart
        Map<String, Object> farDate = report("Notebook", "Books", "Spiral notebook", "Desk", "1/10/2026"); // >100 days apart

        MatchEngine.Result closeRes = MatchEngine.compare(base, sameWeek);
        MatchEngine.Result medRes = MatchEngine.compare(base, sameMonth);
        MatchEngine.Result farRes = MatchEngine.compare(base, farDate);

        // Date component: 1.0 (<=7 days), 0.5 (<=30 days), 0.0 (>30 days). Weight is 10%.
        assertEquals(100, closeRes.getScorePercent());
        assertEquals(95, medRes.getScorePercent());
        assertEquals(90, farRes.getScorePercent());

        assertTrue(closeRes.getReasons().contains("reported around the same date"));
        assertFalse(medRes.getReasons().contains("reported around the same date"));
        assertFalse(farRes.getReasons().contains("reported around the same date"));
    }

    // 7. Completely unrelated item descriptions
    @Test
    public void testCompletelyUnrelatedReports() {
        Map<String, Object> lost = report(
                "Diamond Ring",
                "Jewelry",
                "Gold band with solitaire diamond",
                "Restroom 3rd floor",
                "1/1/2026"
        );
        Map<String, Object> found = report(
                "Winter Jacket",
                "Clothing",
                "Navy blue heavy down coat with fur hood",
                "Football Stadium Gate 4",
                "15/8/2026"
        );

        MatchEngine.Result result = MatchEngine.compare(lost, found);

        assertTrue(result.getScorePercent() < 10);
        assertTrue(result.getReasons().isEmpty());
    }

    // 8. Missing or null attributes
    @Test
    public void testMissingOrNullAttributesDoNotThrow() {
        Map<String, Object> lost = new HashMap<>();
        lost.put("itemName", null);
        lost.put("category", null);
        lost.put("description", null);
        lost.put("location", null);
        lost.put("date", null);
        lost.put("color", null);

        Map<String, Object> found = new HashMap<>(); // empty map

        MatchEngine.Result result = MatchEngine.compare(lost, found);

        assertNotNull(result);
        assertEquals(0, result.getScorePercent());
        assertTrue(result.getReasons().isEmpty());
    }

    // 9. Empty descriptions
    @Test
    public void testEmptyDescriptions() {
        Map<String, Object> lost = report("Watch", "Watches", "", "Station", "5/5/2026");
        Map<String, Object> found = report("Watch", "Watches", "   ", "Station", "5/5/2026");

        MatchEngine.Result result = MatchEngine.compare(lost, found);

        // Name (35%) + Category (20%) + Location (15%) + Date (10%) = 80%
        assertEquals(80, result.getScorePercent());
        assertFalse(result.getReasons().contains("description overlap"));
    }

    // 10. Correct handling of weighted matching scores
    @Test
    public void testWeightedScoreMathematicalFormula() {
        // Name weight = 0.35, Category = 0.20, Description = 0.20, Location = 0.15, Date = 0.10
        // Match ONLY category (20%)
        Map<String, Object> lostOnlyCategory = report("ItemA", "Electronics", "Alpha", "LocA", "1/1/2026");
        Map<String, Object> foundOnlyCategory = report("ItemB", "Electronics", "Beta", "LocB", "1/8/2026");

        MatchEngine.Result result = MatchEngine.compare(lostOnlyCategory, foundOnlyCategory);
        assertEquals(20, result.getScorePercent());

        // Match Name + Category: 35 + 20 = 55%
        lostOnlyCategory.put("itemName", "UniqueGadget");
        foundOnlyCategory.put("itemName", "UniqueGadget");
        MatchEngine.Result nameAndCat = MatchEngine.compare(lostOnlyCategory, foundOnlyCategory);
        assertEquals(55, nameAndCat.getScorePercent());

        // Add Location: 55 + 15 = 70%
        lostOnlyCategory.put("location", "Terminal 2");
        foundOnlyCategory.put("location", "Terminal 2");
        MatchEngine.Result nameCatLoc = MatchEngine.compare(lostOnlyCategory, foundOnlyCategory);
        assertEquals(70, nameCatLoc.getScorePercent());

        // Add Date within 7 days: 70 + 10 = 80%
        foundOnlyCategory.put("date", "2/1/2026");
        MatchEngine.Result withDate = MatchEngine.compare(lostOnlyCategory, foundOnlyCategory);
        assertEquals(80, withDate.getScorePercent());

        // Add Description: 80 + 20 = 100%
        foundOnlyCategory.put("description", "Alpha");
        MatchEngine.Result fullMatch = MatchEngine.compare(lostOnlyCategory, foundOnlyCategory);
        assertEquals(100, fullMatch.getScorePercent());
    }

    // 11. Semantic Synonym & Concept Matching (e.g. charger vs adapter, laptop vs notebook)
    @Test
    public void testSemanticSynonymMatching() {
        Map<String, Object> lost = report(
                "Dell laptop charger",
                "Electronics",
                "Black 65w cord for Dell",
                "Main Library",
                "10/5/2026"
        );
        Map<String, Object> found = report(
                "Dell notebook power adapter",
                "Electronics",
                "Black 65w cable for Dell",
                "Main Library",
                "10/5/2026"
        );

        MatchEngine.Result result = MatchEngine.compare(lost, found);

        assertTrue("Expected score >= 70% for semantic synonyms, got: " + result.getScorePercent(),
                result.getScorePercent() >= 70);
        assertTrue(result.getReasons().contains("similar item name"));
        assertTrue(result.getReasons().contains("description overlap"));
    }

    private Map<String, Object> report(
            String name,
            String category,
            String description,
            String location,
            String date
    ) {
        Map<String, Object> report = new HashMap<>();
        report.put("itemName", name);
        report.put("category", category);
        report.put("description", description);
        report.put("location", location);
        report.put("date", date);
        return report;
    }
}
