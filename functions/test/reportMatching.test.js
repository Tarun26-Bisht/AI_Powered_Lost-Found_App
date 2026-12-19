const test = require("node:test");
const assert = require("node:assert/strict");
const {
  MATCH_THRESHOLD,
  buildMatchRecord,
  buildMatchRecords,
  compareReports,
  matchDocumentId
} = require("../src/reportMatching");

function report(itemName, category, description, location, date) {
  return { itemName, category, description, location, date };
}

test("scores a close lost/found report pair with explainable reasons", () => {
  const lost = report(
    "Black leather wallet",
    "Accessories",
    "Small wallet with silver logo",
    "Central Station",
    "5/8/2026"
  );
  const found = report(
    "Black wallet",
    "Accessories",
    "Leather wallet with silver logo",
    "Central Station",
    "7/8/2026"
  );

  const result = compareReports(lost, found);

  assert.ok(result.scorePercent >= 70);
  assert.equal(result.reasons.length, 5);
  assert.equal(
    buildMatchRecord("lost-1", lost, "found-1", found).data.scorePercent,
    result.scorePercent
  );
});

test("rejects weak pairs and invalid dates from persisted matches", () => {
  const lost = report(
    "Red umbrella",
    "Other",
    "Large red umbrella",
    "North park",
    "5/1/2026"
  );
  const found = report(
    "Blue backpack",
    "Bag",
    "Small blue backpack",
    "South airport",
    "20/8/2026"
  );

  assert.ok(compareReports(lost, found).scorePercent < MATCH_THRESHOLD);
  assert.equal(buildMatchRecord("lost-2", lost, "found-2", found), null);
  assert.equal(
    compareReports(
      { ...lost, date: "31/2/2026" },
      { ...found, date: "31/2/2026" }
    ).scorePercent,
    compareReports(
      { ...lost, date: "" },
      { ...found, date: "" }
    ).scorePercent
  );
});

test("color contributes to matches when both reports provide it", () => {
  const lost = report(
    "Black wallet",
    "Wallet",
    "Leather wallet",
    "Central Station",
    "5/8/2026"
  );
  const found = report(
    "Wallet",
    "Wallet",
    "Leather wallet",
    "Central Station",
    "5/8/2026"
  );
  const legacyScore = compareReports(lost, found).scorePercent;

  const sameColor = compareReports(
    { ...lost, color: "black" },
    { ...found, color: "black" }
  );
  assert.ok(sameColor.scorePercent > legacyScore);
  assert.ok(sameColor.reasons.includes("similar color"));

  const differentColor = compareReports(
    { ...lost, color: "black" },
    { ...found, color: "silver" }
  );
  assert.ok(differentColor.scorePercent < sameColor.scorePercent);
  assert.equal(
    compareReports({ ...lost, color: "black" }, found).scorePercent,
    legacyScore
  );
});

test("match IDs are stable and symmetric to repeated trigger delivery", () => {
  assert.equal(
    matchDocumentId("lost-1", "found-1"),
    matchDocumentId("lost-1", "found-1")
  );
  assert.notEqual(
    matchDocumentId("lost-1", "found-1"),
    matchDocumentId("lost-2", "found-1")
  );
});

test("generates matches only for active opposite-type report pairs", () => {
  const lost = {
    ...report(
      "Black leather wallet",
      "Accessories",
      "Small wallet with silver logo",
      "Central Station",
      "5/8/2026"
    ),
    type: "lost",
    status: "active"
  };
  const found = {
    ...report(
      "Black wallet",
      "Accessories",
      "Leather wallet with silver logo",
      "Central Station",
      "7/8/2026"
    ),
    type: "found",
    status: "active"
  };

  const matches = buildMatchRecords("lost-1", lost, [
    { id: "found-1", data: found },
    { id: "lost-2", data: { ...lost, itemName: "Black wallet" } },
    { id: "inactive-found", data: { ...found, status: "returned" } },
    { id: "weak-found", data: report("Umbrella", "Other", "", "", "") }
  ]);

  assert.equal(matches.length, 1);
  assert.equal(matches[0].data.lostReportId, "lost-1");
  assert.equal(matches[0].data.foundReportId, "found-1");
});
