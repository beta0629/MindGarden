package com.coresolution.consultation.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 패키지 회기 배분 산식 (FE {@code packageSessionAllocation.js} 와 동일 규칙).
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
public final class PackageSessionAllocationRules {

    private PackageSessionAllocationRules() {
    }

    /**
     * 균등 분배. 나머지는 선택 순서대로(먼저 고른 상담사부터) 1회씩 더한다.
     *
     * @param remaining 남은 회기
     * @param count     상담사 수
     * @return 선택 순서 그대로의 회기 수
     */
    public static List<Integer> evenSplit(int remaining, int count) {
        if (count <= 0) {
            return Collections.emptyList();
        }
        int safeRemaining = Math.max(0, remaining);
        int base = safeRemaining / count;
        int extra = safeRemaining % count;
        List<Integer> result = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            result.add(base + (i < extra ? 1 : 0));
        }
        return result;
    }

    /**
     * 합계 일치 여부.
     */
    public static boolean sumMatches(List<Integer> counts, int remaining) {
        if (counts == null) {
            return false;
        }
        long sum = 0;
        for (Integer c : counts) {
            if (c == null) {
                return false;
            }
            sum += c;
        }
        return sum == remaining;
    }
}
