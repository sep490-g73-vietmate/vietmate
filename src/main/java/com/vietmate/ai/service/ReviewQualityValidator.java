package com.vietmate.ai.service;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Anti-spam quality validator for AI itinerary ratings and post-trip place reviews.
 */
public final class ReviewQualityValidator {

    private ReviewQualityValidator() {
    }

    public static String validateAndClean(String rawComment, int minLength, int minUniqueWords) {
        if (rawComment == null) {
            throw new AiRuleException("Vui lòng nhập nhận xét tối thiểu " + minLength + " ký tự.");
        }
        String cleaned = rawComment.trim().replaceAll("\\s+", " ");
        if (cleaned.length() < minLength) {
            throw new AiRuleException("Nhận xét cần tối thiểu " + minLength + " ký tự có nghĩa (hiện tại " + cleaned.length() + " ký tự).");
        }
        if (cleaned.length() > 1000) {
            cleaned = cleaned.substring(0, 1000);
        }

        // Reject single-character / symbol repetition (e.g. "aaaaaaaaaaaa...")
        long distinctChars = cleaned.toLowerCase(Locale.ROOT).chars()
                .filter(c -> !Character.isWhitespace(c))
                .distinct()
                .count();
        if (distinctChars < 5) {
            throw new AiRuleException("Nhận xét chứa ký tự lặp không hợp lệ. Vui lòng chia sẻ trải nghiệm thực tế.");
        }

        String[] tokens = cleaned.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        Set<String> uniqueWords = new HashSet<>();
        for (String t : tokens) {
            if (t.length() >= 2) {
                uniqueWords.add(t);
            }
        }
        if (uniqueWords.size() < minUniqueWords) {
            throw new AiRuleException("Nhận xét quá ngắn hoặc lặp từ (cần ít nhất " + minUniqueWords + " từ khác nhau).");
        }
        return cleaned;
    }
}
