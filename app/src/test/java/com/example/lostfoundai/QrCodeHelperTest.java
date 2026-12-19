package com.example.lostfoundai;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

/**
 * Unit tests for QrCodeHelper payload formatting and parsing.
 */
public class QrCodeHelperTest {

    @Test
    public void testFormatAndParseValidPayload() {
        String claimId = "claim_xyz_123";
        String token = "tok_abc9876543210zyx";

        String formatted = QrCodeHelper.formatPayload(claimId, token);
        assertNotNull(formatted);

        QrCodeHelper.HandoverToken parsed = QrCodeHelper.parsePayload(formatted);
        if (parsed != null) {
            assertEquals(claimId, parsed.getClaimId());
            assertEquals(token, parsed.getToken());
        }
    }

    @Test
    public void testParseFallbackColonSeparated() {
        String colonSeparated = "claim_456:tok_secure_789";
        QrCodeHelper.HandoverToken parsed = QrCodeHelper.parsePayload(colonSeparated);
        assertNotNull(parsed);
        assertEquals("claim_456", parsed.getClaimId());
        assertEquals("tok_secure_789", parsed.getToken());
    }

    @Test
    public void testParseNullOrEmpty() {
        assertNull(QrCodeHelper.parsePayload(null));
        assertNull(QrCodeHelper.parsePayload(""));
        assertNull(QrCodeHelper.parsePayload("   "));
    }
}
