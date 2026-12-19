const { createHash } = require("node:crypto");

const MATCH_THRESHOLD = 30;
const DAY_MILLIS = 24 * 60 * 60 * 1000;

function value(report, field) {
  const fieldValue = report && report[field];
  return typeof fieldValue === "string" ? fieldValue : "";
}

function tokens(text) {
  return new Set(
    text.toLowerCase().match(/[\p{L}\p{N}]+/gu) || []
  );
}

function textSimilarity(first, second) {
  const firstTokens = tokens(first);
  const secondTokens = tokens(second);
  if (firstTokens.size === 0 || secondTokens.size === 0) {
    return 0;
  }

  let intersectionSize = 0;
  for (const token of firstTokens) {
    if (secondTokens.has(token)) {
      intersectionSize += 1;
    }
  }
  const unionSize = firstTokens.size + secondTokens.size - intersectionSize;
  return intersectionSize / unionSize;
}

function dateSimilarity(first, second) {
  const firstDate = parseDate(first);
  const secondDate = parseDate(second);
  if (firstDate === null || secondDate === null) {
    return 0;
  }

  const daysApart = Math.floor(
    Math.abs(firstDate - secondDate) / DAY_MILLIS
  );
  if (daysApart <= 7) {
    return 1;
  }
  return daysApart <= 30 ? 0.5 : 0;
}

function parseDate(value) {
  const match = /^(\d{1,2})\/(\d{1,2})\/(\d{4})$/.exec(value.trim());
  if (!match) {
    return null;
  }

  const day = Number(match[1]);
  const month = Number(match[2]);
  const year = Number(match[3]);
  const timestamp = Date.UTC(year, month - 1, day);
  const parsed = new Date(timestamp);
  if (parsed.getUTCFullYear() !== year
      || parsed.getUTCMonth() !== month - 1
      || parsed.getUTCDate() !== day) {
    return null;
  }
  return timestamp;
}

function compareReports(first, second) {
  const name = textSimilarity(
    value(first, "itemName"),
    value(second, "itemName")
  );
  const category = value(first, "category").trim().toLowerCase()
      === value(second, "category").trim().toLowerCase()
      && value(first, "category").trim() !== ""
      && value(second, "category").trim() !== ""
    ? 1
    : 0;
  const description = textSimilarity(
    value(first, "description"),
    value(second, "description")
  );
  const location = textSimilarity(
    value(first, "location"),
    value(second, "location")
  );
  const date = dateSimilarity(
    value(first, "date"),
    value(second, "date")
  );

  let score = name * 0.35
      + category * 0.20
      + description * 0.20
      + location * 0.15
      + date * 0.10;
  const reasons = [];
  const firstColor = value(first, "color").trim();
  const secondColor = value(second, "color").trim();
  if (firstColor !== "" && secondColor !== "") {
    const color = textSimilarity(firstColor, secondColor);
    score = score * 0.90 + color * 0.10;
    if (color >= 0.6) {
      reasons.push("similar color");
    }
  }

  if (name >= 0.3) {
    reasons.push("similar item name");
  }
  if (category > 0) {
    reasons.push("matching category");
  }
  if (description >= 0.2) {
    reasons.push("description overlap");
  }
  if (location >= 0.3) {
    reasons.push("similar location text");
  }
  if (date >= 0.6) {
    reasons.push("reported around the same date");
  }

  return {
    scorePercent: Math.round(score * 100),
    reasons
  };
}

function matchDocumentId(lostReportId, foundReportId) {
  return createHash("sha256")
    .update(`${lostReportId}\0${foundReportId}`)
    .digest("hex");
}

function buildMatchRecord(lostReportId, lostReport, foundReportId, foundReport) {
  const result = compareReports(lostReport, foundReport);
  if (result.scorePercent < MATCH_THRESHOLD) {
    return null;
  }

  return {
    id: matchDocumentId(lostReportId, foundReportId),
    data: {
      lostReportId,
      foundReportId,
      scorePercent: result.scorePercent,
      reasons: result.reasons
    }
  };
}

function buildMatchRecords(reportId, report, candidates) {
  if (!report
      || report.status !== "active"
      || (report.type !== "lost" && report.type !== "found")) {
    return [];
  }

  const oppositeType = report.type === "lost" ? "found" : "lost";
  const matches = [];
  for (const candidate of candidates) {
    const candidateReport = candidate && candidate.data;
    if (!candidate
        || candidate.id === reportId
        || !candidateReport
        || candidateReport.status !== "active"
        || candidateReport.type !== oppositeType) {
      continue;
    }

    const lostReportId = report.type === "lost" ? reportId : candidate.id;
    const lostReport = report.type === "lost" ? report : candidateReport;
    const foundReportId = report.type === "found" ? reportId : candidate.id;
    const foundReport = report.type === "found" ? report : candidateReport;
    const match = buildMatchRecord(
      lostReportId,
      lostReport,
      foundReportId,
      foundReport
    );
    if (match) {
      matches.push(match);
    }
  }
  return matches;
}

module.exports = {
  MATCH_THRESHOLD,
  buildMatchRecord,
  buildMatchRecords,
  compareReports,
  matchDocumentId
};
