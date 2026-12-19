package com.example.lostfoundai;

import android.graphics.Bitmap;
import android.graphics.Color;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;

import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class QrCodeHelper {

    private static final Pattern CLAIM_ID_PATTERN = Pattern.compile("\"claimId\"\\s*:\\s*\"([^\"]+)\"");
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\"token\"\\s*:\\s*\"([^\"]+)\"");

    private QrCodeHelper() {
    }

    public static Bitmap generateQrBitmap(String content, int width, int height) throws WriterException {
        if (content == null || content.trim().isEmpty()) {
            throw new IllegalArgumentException("QR content cannot be empty.");
        }

        Map<EncodeHintType, Object> hints = new HashMap<>();
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        hints.put(EncodeHintType.MARGIN, 2);

        QRCodeWriter writer = new QRCodeWriter();
        BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, width, height, hints);

        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565);
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                bitmap.setPixel(x, y, matrix.get(x, y) ? Color.BLACK : Color.WHITE);
            }
        }
        return bitmap;
    }

    public static String formatPayload(String claimId, String token) {
        String cleanClaimId = claimId != null ? claimId.trim() : "";
        String cleanToken = token != null ? token.trim() : "";
        return "{\"app\":\"LostFoundAI\",\"claimId\":\"" + cleanClaimId + "\",\"token\":\"" + cleanToken + "\"}";
    }

    public static HandoverToken parsePayload(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }

        String trimmed = raw.trim();
        Matcher claimMatcher = CLAIM_ID_PATTERN.matcher(trimmed);
        Matcher tokenMatcher = TOKEN_PATTERN.matcher(trimmed);

        if (claimMatcher.find() && tokenMatcher.find()) {
            String claimId = claimMatcher.group(1).trim();
            String token = tokenMatcher.group(1).trim();
            if (!claimId.isEmpty() && !token.isEmpty()) {
                return new HandoverToken(claimId, token);
            }
        }

        // Check fallback colon separated (claimId:token)
        if (trimmed.contains(":")) {
            String[] parts = trimmed.split(":", 2);
            if (parts.length == 2 && !parts[0].trim().isEmpty() && !parts[1].trim().isEmpty()) {
                return new HandoverToken(parts[0].trim(), parts[1].trim());
            }
        }

        return null;
    }

    public static final class HandoverToken {
        private final String claimId;
        private final String token;

        public HandoverToken(String claimId, String token) {
            this.claimId = claimId;
            this.token = token;
        }

        public String getClaimId() {
            return claimId;
        }

        public String getToken() {
            return token;
        }
    }
}
