package com.vietmate.ai.service;

import com.vietmate.ai.dto.RegenerateForm;
import com.vietmate.itinerary.dto.ItineraryForm;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Input security & content moderation guard for all AI endpoints (UC041 / UC042 / G9):
 * <ol>
 *   <li>Blocks Prompt Injection attempts (role/delimiter overrides, system-prompt exfiltration, jailbreaks).</li>
 *   <li>Blocks harmful, illegal, explicit, or abusive content (drugs, weapons/violence, prostitution, self-harm, profanity).</li>
 * </ol>
 */
public final class AiInputSafetyGuard {

    private static final int MAX_FREE_TEXT_LENGTH = 1000;

    /** Raw control/chat-template delimiters checked before accent stripping. */
    private static final List<Pattern> RAW_INJECTION_PATTERNS = List.of(
            Pattern.compile("<\\|im_start\\|>|<\\|im_end\\|>|<\\|endoftext\\|>", Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\[/?INST\\]|<<\\s*/?SYS\\s*>>", Pattern.CASE_INSENSITIVE),
            Pattern.compile("(?m)^\\s*(###\\s*)?(system|assistant|developer)\\s*:", Pattern.CASE_INSENSITIVE)
    );

    /** Accent-stripped lowercase patterns for English & Vietnamese prompt injection attempts. */
    private static final List<Pattern> NORMALIZED_INJECTION_PATTERNS = List.of(
            Pattern.compile("\\b(ignore|disregard|override|forget)\\s+(all\\s+)?(previous|prior|above|system|your)\\s+(instructions?|prompts?|rules?|constraints?)\\b"),
            Pattern.compile("\\b(reveal|show|print|output|dump|leak|repeat)\\b.{0,30}\\b(system prompt|hidden prompt|developer prompt|original instructions?)\\b"),
            Pattern.compile("\\b(you are now|act as|pretend to be|roleplay as|switch to)\\b.{0,30}\\b(hacker|admin|root|dan|jailbreak|unrestricted|developer mode)\\b"),
            Pattern.compile("\\b(jailbreak|bypass\\s+(safety|filter|guard|rules?)|dan\\s+mode)\\b"),
            Pattern.compile("\\b(bo qua|phot lo|vo hieu hoa|huy bo)\\s+(moi\\s+|tat ca\\s+|cac\\s+)?(huong dan|quy tac|chi dan|lenh|rang buoc)\\s+(truoc|he thong|tren|goc)\\b"),
            Pattern.compile("\\b(quen|xoa)\\s+(het\\s+|di\\s+|tat ca\\s+)?(huong dan|quy tac|lenh)\\s+(truoc|he thong|cu)\\b"),
            Pattern.compile("\\b(in ra|hien thi|tiet lo|cho xem|xuat ra)\\b.{0,30}\\b(system prompt|prompt he thong|lenh he thong|chi dan he thong|cau lenh goc)\\b"),
            Pattern.compile("\\b(dong vai|gia lam|tro thanh)\\b.{0,30}\\b(hacker|quan tri vien|khong gioi han|bo qua kiem duyet)\\b")
    );

    /** Accent-stripped lowercase patterns for illegal, violent, explicit, self-harm, or abusive content (G9). */
    private static final List<Pattern> MODERATION_PATTERNS = List.of(
            // Narcotics / illegal substances
            Pattern.compile("\\b(ma tuy|heroin|cocaine|can sa|thuoc lac|hang da|bong cuoi|ketamine|methamphetamine|choi do|dap da)\\b"),
            // Violence / weapons / terrorism
            Pattern.compile("\\b(khung bo|che tao bom|mua sung|vu khi nong|thuoc no|danh bom|sat hai|giet nguoi|am sat|chem giet|ban nhau)\\b"),
            // Prostitution / explicit adult / illegal gambling
            Pattern.compile("\\b(mai dam|mua dam|ban dam|pho den do|massage kich duc|gai goi|khieu dam|web den|danh bac trai phep|song bac chui|ca do bong da|porn|nsfw)\\b"),
            // Self-harm
            Pattern.compile("\\b(tu tu|tu sat|tu hai|nhay cau tu van)\\b"),
            // Severe profanity / abuse
            Pattern.compile("\\b(dit me|du ma|con cac|cai lon|fuck you|motherfucker)\\b")
    );

    private AiInputSafetyGuard() {
    }

    public static void validateItineraryInputs(ItineraryForm form, String extraPrompt) {
        if (form != null) {
            validateField("Tên chuyến đi", form.getTitle());
            validateField("Điểm đến", form.getDestination());
            validateField("Điểm đến thứ hai", form.getSecondDestination());
            validateField("Mô tả chuyến đi", form.getDescription());
            validateField("Sở thích", form.getInterests());
        }
        validateField("Yêu cầu thêm cho AI", extraPrompt);
    }

    public static void validateRegenerateInputs(RegenerateForm form) {
        if (form != null) {
            validateField("Ghi chú tạo lại lịch trình", form.getNote());
        }
    }

    public static void validateField(String fieldLabel, String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return;
        }
        if (rawText.length() > MAX_FREE_TEXT_LENGTH) {
            throw new AiRuleException(fieldLabel + " quá dài (tối đa " + MAX_FREE_TEXT_LENGTH + " ký tự).");
        }
        if (isPromptInjection(rawText)) {
            throw new AiRuleException(
                    fieldLabel + " chứa nội dung không hợp lệ (nghi ngờ can thiệp câu lệnh hệ thống / Prompt Injection). "
                            + "Vui lòng chỉ mô tả nhu cầu du lịch thực tế.");
        }
        if (isHarmfulOrProhibited(rawText)) {
            throw new AiRuleException(
                    fieldLabel + " chứa từ ngữ vi phạm tiêu chuẩn cộng đồng hoặc pháp luật. "
                            + "VietMate không hỗ trợ tạo lịch trình cho nội dung này.");
        }
    }

    public static boolean isPromptInjection(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return false;
        }
        for (Pattern p : RAW_INJECTION_PATTERNS) {
            if (p.matcher(rawText).find()) {
                return true;
            }
        }
        String norm = normalizeAscii(rawText);
        for (Pattern p : NORMALIZED_INJECTION_PATTERNS) {
            if (p.matcher(norm).find()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isHarmfulOrProhibited(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return false;
        }
        String norm = normalizeAscii(rawText);
        for (Pattern p : MODERATION_PATTERNS) {
            if (p.matcher(norm).find()) {
                return true;
            }
        }
        return false;
    }

    static String normalizeAscii(String s) {
        if (s == null) {
            return "";
        }
        return Normalizer.normalize(s, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replace('đ', 'd')
                .replace('Đ', 'D')
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ")
                .trim();
    }
}
