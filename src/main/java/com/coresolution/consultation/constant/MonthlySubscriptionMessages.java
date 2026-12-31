package com.coresolution.consultation.constant;

/**
 * 월 정액 패키지 사용자 안내 문구.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionMessages {

    public static final String MSG_TENANT_REQUIRED =
            "센터 정보를 확인할 수 없습니다. 다시 로그인해 주세요.";

    public static final String MSG_USAGE_TYPE_INVALID =
            "패키지 이용 방식을 확인할 수 없습니다. 패키지 설정을 확인해 주세요.";

    public static final String MSG_PERIOD_START_REQUIRED = "이용 시작일을 입력해 주세요.";
    public static final String MSG_PERIOD_END_REQUIRED = "이용 종료일을 입력해 주세요.";
    public static final String MSG_PERIOD_RANGE_INVALID = "이용 종료일은 시작일보다 빠를 수 없습니다.";
    public static final String MSG_ANCHOR_DAY_INVALID = "이용 기준일은 1일부터 31일 사이여야 합니다.";
    public static final String MSG_START_ANCHOR_MISMATCH =
            "이용 시작일이 이용 기준일과 맞지 않습니다. 이용 기간을 확인해 주세요.";
    public static final String MSG_WEEKDAY_REQUIRED = "상담 요일을 선택해 주세요.";
    public static final String MSG_WEEKDAY_INVALID = "상담 요일을 다시 선택해 주세요.";

    public static final String MSG_PACKAGE_NOT_FOUND =
            "선택한 패키지를 찾을 수 없습니다. 패키지를 다시 선택해 주세요.";
    public static final String MSG_COMBINED_NOT_ALLOWED =
            "월 정액 패키지는 다른 패키지와 함께 선택할 수 없습니다. 따로 배정해 주세요.";
    public static final String MSG_USAGE_TYPE_CHANGE_NOT_ALLOWED =
            "이용 방식이 다른 패키지로는 바꿀 수 없습니다. 새로 배정해 주세요.";

    public static final String MSG_PREVIEW_PACKAGE_REQUIRED = "월 정액 패키지를 선택해 주세요.";

    public static final String MSG_MERGE_NOT_ALLOWED =
            "월 정액 패키지는 다른 패키지와 회기를 합칠 수 없습니다. 새로 배정해 주세요.";
    public static final String MSG_SUCCESSION_NOT_ALLOWED =
            "월 정액 패키지의 회기는 다른 분께 넘길 수 없습니다.";
    public static final String MSG_ONLINE_PURCHASE_NOT_ALLOWED =
            "월 정액 패키지는 온라인으로 구매할 수 없습니다. 센터에 문의해 주세요.";

    public static final String MSG_DATE_OUT_OF_PERIOD =
            "선택한 날짜는 월 정액 이용 기간이 아닙니다. 이용 기간을 확인해 주세요.";
    public static final String MSG_WEEK_ALREADY_BOOKED =
            "이미 같은 주에 예약이 있어 추가로 잡을 수 없습니다.";
    public static final String MSG_CENTER_CANCELLATION_ALREADY_REPLACED =
            "센터 사정으로 취소된 이번 주 예약은 이미 다른 날에 보충했습니다. 다른 주를 선택해 주세요.";
    public static final String MSG_SCHEDULE_NOT_LINKABLE =
            "이 일정에는 월 정액 회기를 쓸 수 없습니다. 상담사·내담자와 예약 상태를 확인해 주세요.";
    /** 인자: 겹치는 월 정액의 이용 시작일, 종료일. */
    public static final String MSG_PERIOD_OVERLAP_FMT =
            "이미 같은 기간에 이용 중인 월 정액이 있습니다(%s ~ %s). 이용 시작일을 확인해 주세요.";
    public static final String MSG_CANCELLATION_CATEGORY_INVALID =
            "취소 구분을 확인할 수 없습니다. 센터 사정, 내담자 사정, 기타 중에서 다시 선택해 주세요.";

    public static final String MSG_REFUND_PERIOD_ENDED =
            "이용 기간이 끝난 월 정액 패키지는 환불할 수 없습니다.";
    /** 인자: 남은 회기 수. */
    public static final String MSG_REFUND_ALL_REMAINING_ONLY_FMT =
            "월 정액 패키지는 남은 회기(%d회)를 한 번에 환불해야 합니다. 환불 회기를 다시 입력해 주세요.";
    /** 인자: 예정된 예약 수. */
    public static final String MSG_REFUND_OPEN_BOOKING_EXISTS_FMT =
            "아직 끝나지 않은 예약이 %d건 있어 환불 금액을 정할 수 없습니다. "
                    + "예약을 취소하거나 완료 처리한 뒤 다시 환불해 주세요.";

    public static final String MSG_REFUND_PREVIEW_NOT_MONTHLY = "월 정액 패키지만 환불 금액을 미리 확인할 수 있습니다.";

    public static final String MSG_EXPIRE_NOT_MONTHLY = "월 정액 패키지만 남은 회기를 소멸 처리할 수 있습니다.";

    public static final String MSG_SINGLE_PRICE_NOT_FOUND =
            "1회기 상담 상품이 없어 1회 상담 금액을 확인할 수 없습니다. 패키지 요금에서 1회기 상담 상품을 등록해 주세요.";
    public static final String MSG_SINGLE_PRICE_AMBIGUOUS =
            "사용 중인 1회기 상담 상품의 가격이 서로 달라 1회 상담 금액을 정할 수 없습니다. "
                    + "패키지 요금에서 가격을 같게 맞추거나 한 개만 사용으로 남겨 주세요.";
    public static final String MSG_SINGLE_PRICE_INVALID =
            "1회기 상품의 가격이 올바르지 않습니다. 패키지 요금에서 가격을 확인해 주세요.";

    public static final String MSG_REFUND_BASIS_CODE_REQUIRED =
            "월 정액 패키지는 환불 기준 단회 상품을 선택해 주세요.";
    public static final String MSG_REFUND_BASIS_CODE_INVALID =
            "환불 기준 단회 상품을 확인할 수 없습니다. 활성 1회기 상담 상품을 다시 선택해 주세요.";
    public static final String MSG_REFUND_BASIS_SNAPSHOT_MISSING =
            "이용 중인 월 정액에 환불 기준 단회 상품이 지정되어 있지 않습니다. "
                    + "새로 배정할 때는 월 정액 상품에서 기준 단회 상품을 지정해 주세요.";
    public static final String MSG_REFUND_BASIS_SNAPSHOT_ON_MAPPING_MISSING =
            "상품에서 환불 기준 단회 상품을 지정해 주세요.";
    /** 패키지 코드·이름으로 월 정액 상품을 유일하게 찾지 못할 때. */
    public static final String MSG_REFUND_BASIS_MONTHLY_PRODUCT_UNIDENTIFIABLE =
            "월 정액 상품을 특정할 수 없어 환불 기준을 확인할 수 없습니다.";
    public static final String MSG_MAPPING_BOOKING_CHOICE_REQUIRED =
            "회기권과 월 정액이 함께 있어 어느 쪽에서 차감할지 정할 수 없습니다. 예약할 때 배정을 선택해 주세요.";

    /** 회기권 잔여가 남아 월 정액 시작일을 미룰 때. 인자: 남은 회기 수. */
    public static final String MSG_DEFERRED_START_AFTER_SESSION_PASS_FMT =
            "남은 회기 %d회 사용 후 시작";

    public static final String MSG_DEFERRED_WEEKDAY_REQUIRED =
            "회기권 잔여가 있어 월 정액 시작일은 나중에 정해집니다. 상담 요일을 선택해 주세요.";

    public static final String MSG_DEFERRED_ALREADY_EXISTS =
            "이미 회기 소진 후 시작할 월 정액이 대기 중입니다. 기존 배정을 확인해 주세요.";

    private MonthlySubscriptionMessages() {
    }
}
