package com.coresolution.consultation.sct.util;

import java.nio.charset.Charset;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import com.coresolution.consultation.sct.constant.SctConstants;
import com.coresolution.consultation.sct.constant.SctFormType;
import org.springframework.util.StringUtils;

/**
 * SCT 초대 SMS 본문 조립·EUC-KR 바이트 계산.
 *
 * <p>초대 발송 SSOT는 LMS 본문 {@link #buildLmsInviteBody} 이다.
 * 센터명은 테넌트 동적 주입이며, blank 시 {@value #DEFAULT_CENTER_NAME} 폴백.
 * 특정 센터명 하드코딩 금지.</p>
 *
 * <p>LMS 본문은 EUC-KR 90B를 초과하므로 Solapi가 text 길이 기준으로 자동 LMS 전환한다
 * ({@code type}/{@code subject} 미지정).</p>
 *
 * <p>단문 {@link #buildShortSmsBody} 는 레거시·바이트 측정용으로 유지하며,
 * 초대 {@code dispatchSms} 기본 경로에서는 사용하지 않는다.</p>
 *
 * @author MindGarden
 * @since 2026-11-27
 */
public final class SctSmsMessageBuilder {

    /** 테넌트명 미조회·blank 시 안전한 폴백(특정 센터명 금지). */
    public static final String DEFAULT_CENTER_NAME = "센터";

    private static final Charset EUC_KR = Charset.forName("EUC-KR");
    private static final DateTimeFormatter MONTH_DAY_SPACED =
            DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN);
    private static final DateTimeFormatter MONTH_DAY_COMPACT =
            DateTimeFormatter.ofPattern("M월d일", Locale.KOREAN);

    private SctSmsMessageBuilder() {
    }

    /**
     * 양식 유형 → SMS 짧은 제목(단문 레거시).
     *
     * @param formType ADULT/ADOLESCENT/CHILD/ISCT-*
     * @return 짧은 제목
     */
    public static String shortTitleForFormType(String formType) {
        if (!StringUtils.hasText(formType)) {
            return "문장완성";
        }
        try {
            SctFormType type = SctFormType.fromCode(formType.trim());
            return switch (type) {
                case ADULT, ISCT_S50 -> "성인 문장완성";
                case ISCT_M50 -> "기혼 문장완성";
                case ADOLESCENT, ISCT_50 -> "청소년 문장완성";
                case CHILD -> "아동 문장완성";
            };
        } catch (IllegalArgumentException ex) {
            return "문장완성";
        }
    }

    /**
     * 바이트 초과 시 쓰는 짧은 청소년 제목(URL 길이만으로 선택).
     *
     * @return 청소년 질문지
     */
    public static String shortTitleAdolescentCompact() {
        return "청소년 질문지";
    }

    /**
     * 한국어 월·일 (공백 포함: {@code 12월 9일}).
     *
     * @param expiresAt 만료 시각
     * @return 월·일
     */
    public static String formatKoreanMonthDaySpaced(LocalDateTime expiresAt) {
        if (expiresAt == null) {
            throw new IllegalArgumentException("expiresAt required");
        }
        return expiresAt.format(MONTH_DAY_SPACED);
    }

    /**
     * 한국어 월·일 (공백 제거: {@code 12월9일}) — URL이 길 때 바이트 절약.
     *
     * @param expiresAt 만료 시각
     * @return 월·일
     */
    public static String formatKoreanMonthDayCompact(LocalDateTime expiresAt) {
        if (expiresAt == null) {
            throw new IllegalArgumentException("expiresAt required");
        }
        return expiresAt.format(MONTH_DAY_COMPACT);
    }

    /**
     * EUC-KR 바이트 길이.
     *
     * @param text 본문
     * @return 바이트 수
     */
    public static int eucKrByteLength(String text) {
        if (text == null) {
            return 0;
        }
        return text.getBytes(EUC_KR).length;
    }

    /**
     * 테넌트 센터명 정규화. blank → {@link #DEFAULT_CENTER_NAME}.
     *
     * @param centerName 테넌트 표시명
     * @return 비어 있지 않은 센터명
     */
    public static String resolveCenterName(String centerName) {
        if (!StringUtils.hasText(centerName)) {
            return DEFAULT_CENTER_NAME;
        }
        return centerName.trim();
    }

    /**
     * 양식 유형 → LMS 질문지 종류 라벨.
     *
     * @param formType 양식 코드
     * @return 라벨
     */
    public static String formTypeLabel(String formType) {
        return switch (safeFormType(formType)) {
            case ADULT -> "성인용";
            case ADOLESCENT -> "청소년용";
            case CHILD -> "아동용";
            case ISCT_50 -> "아동·청소년용";
            case ISCT_S50 -> "성인용(미혼·일반)";
            case ISCT_M50 -> "성인 기혼자용";
        };
    }

    /**
     * 단문 SMS 본문 조립(레거시). ≤90B가 되도록 날짜 공백·청소년 제목을 단계적으로 축소한다.
     * 초대 발송 기본 경로는 {@link #buildLmsInviteBody} 를 사용한다.
     *
     * @param centerName       테넌트 센터명(blank → {@link #DEFAULT_CENTER_NAME})
     * @param formType         양식 유형
     * @param expiresAt        만료
     * @param absoluteShortUrl 절대 단축 URL
     * @return 본문(≤90B) 또는 null(초과 시)
     */
    public static String buildShortSmsBody(
            String centerName, String formType, LocalDateTime expiresAt, String absoluteShortUrl) {
        if (!StringUtils.hasText(absoluteShortUrl) || expiresAt == null) {
            return null;
        }
        String brand = resolveCenterName(centerName);
        String primaryTitle = shortTitleForFormType(formType);
        String spaced = buildBody(brand, primaryTitle, formatKoreanMonthDaySpaced(expiresAt), absoluteShortUrl);
        if (eucKrByteLength(spaced) <= SctConstants.SMS_EUC_KR_MAX_BYTES) {
            return spaced;
        }
        String compactDate = buildBody(
                brand, primaryTitle, formatKoreanMonthDayCompact(expiresAt), absoluteShortUrl);
        if (eucKrByteLength(compactDate) <= SctConstants.SMS_EUC_KR_MAX_BYTES) {
            return compactDate;
        }
        if (allowsAdolescentCompactTitle(formType)) {
            String adolescentCompact = buildBody(
                    brand,
                    shortTitleAdolescentCompact(),
                    formatKoreanMonthDayCompact(expiresAt),
                    absoluteShortUrl);
            if (eucKrByteLength(adolescentCompact) <= SctConstants.SMS_EUC_KR_MAX_BYTES) {
                return adolescentCompact;
            }
        }
        return null;
    }

    /**
     * 단문 축소 단계의 최종(가장 compact) 시도본 EUC-KR 바이트 수.
     * {@link #buildShortSmsBody}가 null일 때 overflow 로그용.
     *
     * @param centerName       테넌트 센터명
     * @param formType         양식 유형
     * @param expiresAt        만료
     * @param absoluteShortUrl 절대 단축 URL(resolver 값)
     * @return 최종 시도본 바이트 수(입력 불가면 0)
     */
    public static int measureMostCompactShortSmsEucKrBytes(
            String centerName, String formType, LocalDateTime expiresAt, String absoluteShortUrl) {
        if (!StringUtils.hasText(absoluteShortUrl) || expiresAt == null) {
            return 0;
        }
        String brand = resolveCenterName(centerName);
        String compactDate = formatKoreanMonthDayCompact(expiresAt);
        if (allowsAdolescentCompactTitle(formType)) {
            return eucKrByteLength(buildBody(
                    brand, shortTitleAdolescentCompact(), compactDate, absoluteShortUrl));
        }
        return eucKrByteLength(buildBody(
                brand, shortTitleForFormType(formType), compactDate, absoluteShortUrl));
    }

    /**
     * SCT 초대 LMS 본문(기본 발송). 단축·공개 URL은 호출측에서 선택해 전달한다.
     *
     * <p>문의번호 blank → 괄호·번호 생략 문구.
     * 센터명 blank → {@link #DEFAULT_CENTER_NAME}.</p>
     *
     * @param centerName  테넌트 센터명
     * @param formType    양식
     * @param expiresAt   만료
     * @param officePhone 사무실 문의번호(없으면 생략)
     * @param absoluteUrl 작성 링크(단축 우선 또는 공개)
     * @return LMS 본문
     */
    public static String buildLmsInviteBody(
            String centerName,
            String formType,
            LocalDateTime expiresAt,
            String officePhone,
            String absoluteUrl) {
        if (expiresAt == null) {
            throw new IllegalArgumentException("expiresAt required");
        }
        if (!StringUtils.hasText(absoluteUrl)) {
            throw new IllegalArgumentException("absoluteUrl required");
        }
        String center = resolveCenterName(centerName);
        String typeLabel = formTypeLabel(formType);
        String date = formatKoreanMonthDaySpaced(expiresAt);
        String inquiryLine;
        if (StringUtils.hasText(officePhone)) {
            inquiryLine = "작성 중 궁금한 점이 있으시면 센터("
                    + officePhone.trim()
                    + ")로 연락 부탁드립니다.";
        } else {
            inquiryLine = "작성 중 궁금한 점이 있으시면 센터로 연락 부탁드립니다.";
        }
        return "[" + center + "] 안녕하세요, " + center + "입니다.\n"
                + "\n"
                + "상담 전 사전 이해를 돕기 위한\n"
                + typeLabel + " 문장완성 질문지를 보내드립니다.\n"
                + "\n"
                + "■ 작성 안내\n"
                + "· 소요시간: 약 20~30분 (중간 임시저장 가능)\n"
                + "· 본인확인: 휴대폰 인증 후 바로 작성\n"
                + "· 작성기한: " + date + "까지\n"
                + "\n"
                + "편안한 시간에 떠오르는 생각을 자연스럽게 적어 주세요.\n"
                + inquiryLine + "\n"
                + "\n"
                + "▶ 질문지 작성하기\n"
                + absoluteUrl;
    }

    private static String buildBody(
            String centerName, String shortTitle, String koreanMonthDay, String absoluteUrl) {
        return "[" + centerName + "] " + shortTitle + " " + koreanMonthDay + "까지\n" + absoluteUrl;
    }

    private static boolean allowsAdolescentCompactTitle(String formType) {
        SctFormType type = safeFormType(formType);
        return type.isTeenBand();
    }

    private static SctFormType safeFormType(String formType) {
        if (!StringUtils.hasText(formType)) {
            return SctFormType.ADULT;
        }
        try {
            return SctFormType.fromCode(formType.trim());
        } catch (IllegalArgumentException ex) {
            return SctFormType.ADULT;
        }
    }
}
