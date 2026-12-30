package com.coresolution.consultation.service.impl;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.coresolution.consultation.constant.FinancialTransactionConstants;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ShopClientOrderLine;
import com.coresolution.consultation.entity.erp.financial.FinancialTransaction;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ShopClientOrderLineRepository;
import com.coresolution.consultation.repository.erp.financial.FinancialTransactionRepository;
import com.coresolution.consultation.service.AmountManagementService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 금액 관리 중앙화 서비스 구현체
 * 모든 금액 관련 로직을 통합하여 정확성과 일관성을 보장
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-09-19
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AmountManagementServiceImpl implements AmountManagementService {
    
    private final ConsultantClientMappingRepository mappingRepository;
    private final FinancialTransactionRepository financialTransactionRepository;
    private final PersonalDataEncryptionUtil encryptionUtil;
    /** Path B 주문 스코프 INCOME(relatedEntityId=주문 PK) amount-info 병합용 */
    private final ShopClientOrderLineRepository shopClientOrderLineRepository;
    
    @Override
    @Transactional(readOnly = true)
    public Long getAccurateTransactionAmount(ConsultantClientMapping mapping) {
        log.info("💰 정확한 거래 금액 결정: MappingID={}", mapping.getId());

        // SSOT: shop PAID 에서는 packagePrice 를 lineTotal 과 sync 한 뒤 호출한다
        // (ErpShopConsultationFulfillmentHook.syncPackagePriceFromLineTotal).
        // 방어: sync 전·레거시 stale package 대비 paymentAmount 가 양수이고 package 와 다르면
        // PAID paymentAmount 를 우선한다 (ERP INCOME = 실결제액).
        boolean packageValid = mapping.getPackagePrice() != null && mapping.getPackagePrice() > 0;
        boolean paymentValid = mapping.getPaymentAmount() != null && mapping.getPaymentAmount() > 0;

        if (packageValid && paymentValid
                && !mapping.getPackagePrice().equals(mapping.getPaymentAmount())) {
            log.warn(
                    "⚠️ PaymentAmount 우선 (PackagePrice 불일치/stale): package={}, payment={}",
                    mapping.getPackagePrice(),
                    mapping.getPaymentAmount());
            return mapping.getPaymentAmount();
        }

        if (packageValid) {
            log.info("✅ PackagePrice 사용: {}원", mapping.getPackagePrice());
            return mapping.getPackagePrice();
        }

        if (paymentValid) {
            log.warn("⚠️ PaymentAmount 사용 (PackagePrice 미설정 또는 0): {}원", mapping.getPaymentAmount());
            return mapping.getPaymentAmount();
        }

        log.error("❌ 유효한 금액이 없습니다: PackagePrice={}, PaymentAmount={}",
            mapping.getPackagePrice(), mapping.getPaymentAmount());
        return null;
    }
    
    @Override
    @Transactional(readOnly = true)
    public AmountValidationResult validateAmount(ConsultantClientMapping mapping, Long inputAmount) {
        log.info("🔍 금액 검증 시작: MappingID={}, InputAmount={}", mapping.getId(), inputAmount);
        
        Map<String, Long> detectedAmounts = new HashMap<>();
        detectedAmounts.put("packagePrice", mapping.getPackagePrice());
        detectedAmounts.put("paymentAmount", mapping.getPaymentAmount());
        detectedAmounts.put("inputAmount", inputAmount);
        
        // 1. 기본 유효성 검사
        if (inputAmount == null || inputAmount <= 0) {
            return new AmountValidationResult(false, "입력 금액이 유효하지 않습니다.", null, detectedAmounts);
        }
        
        // 2. packagePrice와 비교
        if (mapping.getPackagePrice() != null) {
            if (!inputAmount.equals(mapping.getPackagePrice())) {
                long difference = Math.abs(inputAmount - mapping.getPackagePrice());
                String message = String.format("패키지 가격과 입력 금액이 다릅니다. 차이: %,d원 (패키지: %,d원, 입력: %,d원)", 
                    difference, mapping.getPackagePrice(), inputAmount);
                
                // 차이가 10% 이상이면 오류, 아니면 경고
                boolean isValid = difference <= (mapping.getPackagePrice() * 0.1);
                return new AmountValidationResult(isValid, message, mapping.getPackagePrice(), detectedAmounts);
            }
        }
        
        // 3. 기존 paymentAmount와 비교
        if (mapping.getPaymentAmount() != null && !inputAmount.equals(mapping.getPaymentAmount())) {
            long difference = Math.abs(inputAmount - mapping.getPaymentAmount());
            String message = String.format("기존 결제 금액과 다릅니다. 차이: %,d원", difference);
            log.warn("💰 " + message);
        }
        
        return new AmountValidationResult(true, "금액 검증 통과", inputAmount, detectedAmounts);
    }
    
    @Override
    @Transactional(readOnly = true)
    public boolean isDuplicateTransaction(Long mappingId, FinancialTransaction.TransactionType transactionType) {
        String tenantId = TenantContextHolder.getTenantId();
        boolean exists = financialTransactionRepository.existsByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndTransactionTypeAndIsDeletedFalse(
            tenantId, mappingId, 
            "CONSULTANT_CLIENT_MAPPING", 
            transactionType
        );
        
        if (exists) {
            log.warn("🚫 중복 거래 감지: MappingID={}, TransactionType={}", mappingId, transactionType);
        }
        
        return exists;
    }
    
    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getIntegratedAmountInfo(Long mappingId) {
        log.info("📊 통합 금액 정보 조회: MappingID={}", mappingId);
        
        Optional<ConsultantClientMapping> mappingOpt = mappingRepository.findByTenantIdAndId(
            TenantContextHolder.getRequiredTenantId(), mappingId);
        if (mappingOpt.isEmpty()) {
            return Map.of("error", "매핑을 찾을 수 없습니다.");
        }
        
        ConsultantClientMapping mapping = mappingOpt.get();
        Map<String, Object> amountInfo = new HashMap<>();

        if (mapping.getClient() != null) {
            amountInfo.put("clientId", mapping.getClient().getId());
            String rawClientName = mapping.getClient().getName();
            amountInfo.put("clientName",
                rawClientName != null && !rawClientName.isEmpty()
                    ? encryptionUtil.safeDecrypt(rawClientName) : rawClientName);
        }
        if (mapping.getConsultant() != null) {
            amountInfo.put("consultantId", mapping.getConsultant().getId());
            String rawConsultantName = mapping.getConsultant().getName();
            amountInfo.put("consultantName",
                rawConsultantName != null && !rawConsultantName.isEmpty()
                    ? encryptionUtil.safeDecrypt(rawConsultantName) : rawConsultantName);
        }
        
        // 기본 금액 정보
        amountInfo.put("mappingId", mappingId);
        amountInfo.put("packagePrice", mapping.getPackagePrice());
        amountInfo.put("paymentAmount", mapping.getPaymentAmount());
        amountInfo.put("packageName", mapping.getPackageName());
        // Path B SSOT: sync 후 packageName=titleSnapshot. 표시는 productTitle 우선.
        amountInfo.put("productTitle", mapping.getPackageName());
        amountInfo.put("totalSessions", mapping.getTotalSessions());
        amountInfo.put("remainingSessions", mapping.getRemainingSessions());
        amountInfo.put("mappingStatusDisplay", toMappingStatusDisplay(mapping.getStatus()));
        amountInfo.put("mappingPaymentStatusDisplay", toMappingPaymentStatusDisplay(mapping.getPaymentStatus()));
        // 결제 참조 — 컨트롤러에서 PaymentReferenceVisibility 로 역할별 스크럽
        amountInfo.put("paymentReference", mapping.getPaymentReference());
        
        // 정확한 거래 금액 결정
        Long accurateAmount = getAccurateTransactionAmount(mapping);
        amountInfo.put("accurateAmount", accurateAmount);
        
        // 금액 일관성 검사
        AmountConsistencyResult consistency = checkAmountConsistency(mappingId);
        amountInfo.put("isConsistent", consistency.isConsistent());
        amountInfo.put("consistencyMessage", consistency.getInconsistencyReason());
        amountInfo.put("recommendation", consistency.getRecommendation());
        
        // 관련 ERP 거래 조회 (매핑 INCOME + Path B REFUND EXPENSE 등)
        String tenantId = TenantContextHolder.getTenantId();
        List<FinancialTransaction> relatedTransactions = loadMappingRelatedTransactions(tenantId, mappingId);
        
        amountInfo.put("relatedTransactionCount", relatedTransactions.size());
        List<Map<String, Object>> transactionList = new java.util.ArrayList<>();
        BigDecimal refundedSum = BigDecimal.ZERO;
        for (FinancialTransaction t : relatedTransactions) {
            Map<String, Object> txMap = new HashMap<>();
            txMap.put("id", t.getId());
            txMap.put("amount", t.getAmount());
            txMap.put("type", t.getTransactionType());
            txMap.put("subcategory", t.getSubcategory());
            txMap.put("description", t.getDescription());
            txMap.put("createdAt", t.getCreatedAt());
            transactionList.add(txMap);
            if (t.getTransactionType() == FinancialTransaction.TransactionType.EXPENSE
                    && FinancialTransactionConstants.isRefundSubcategory(t.getSubcategory())
                    && t.getAmount() != null) {
                refundedSum = refundedSum.add(t.getAmount());
            }
        }
        amountInfo.put("relatedTransactions", transactionList);
        // 저장된 환불 원장 합. 없으면 키를 두지 않아 화면이 notes 추정 금액을 쓰지 않게 한다.
        if (refundedSum.compareTo(BigDecimal.ZERO) > 0) {
            amountInfo.put("refundedAmount", refundedSum.longValue());
        }

        // 회기당 단가 계산
        if (mapping.getTotalSessions() != null && accurateAmount != null) {
            long pricePerSession = mapping.getTotalSessions() > 0 ? accurateAmount / mapping.getTotalSessions() : accurateAmount;
            amountInfo.put("pricePerSession", pricePerSession);
        }
        
        return amountInfo;
    }
    
    @Override
    public void recordAmountChange(Long mappingId, Long oldAmount, Long newAmount, String changeReason, String changedBy) {
        log.info("📝 금액 변경 이력 기록: MappingID={}, Old={}, New={}, Reason={}, By={}", 
            mappingId, oldAmount, newAmount, changeReason, changedBy);
        
        // 금액 변경 이력을 매핑의 notes에 추가
        Optional<ConsultantClientMapping> mappingOpt = mappingRepository.findByTenantIdAndId(
            TenantContextHolder.getRequiredTenantId(), mappingId);
        if (mappingOpt.isPresent()) {
            ConsultantClientMapping mapping = mappingOpt.get();
            String changeRecord = String.format("[%s] 금액 변경: %,d원 → %,d원 (사유: %s, 변경자: %s)", 
                LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")),
                oldAmount != null ? oldAmount : 0, 
                newAmount != null ? newAmount : 0, 
                changeReason, 
                changedBy);
            
            String existingNotes = mapping.getNotes();
            String updatedNotes = existingNotes != null ? existingNotes + "\n" + changeRecord : changeRecord;
            mapping.setNotes(updatedNotes);
            mapping.setUpdatedAt(LocalDateTime.now());
            
            mappingRepository.save(mapping);
            log.info("✅ 금액 변경 이력 기록 완료");
        }
    }
    
    @Override
    @Transactional(readOnly = true)
    public AmountConsistencyResult checkAmountConsistency(Long mappingId) {
        log.info("🔍 금액 일관성 검사: MappingID={}", mappingId);
        
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Optional<ConsultantClientMapping> mappingOpt = mappingRepository.findByTenantIdAndId(tenantId, mappingId);
        if (mappingOpt.isEmpty()) {
            return new AmountConsistencyResult(false, "매핑을 찾을 수 없습니다.", Map.of(), "매핑 ID를 확인하세요.");
        }
        
        ConsultantClientMapping mapping = mappingOpt.get();
        Map<String, Long> amountBreakdown = new HashMap<>();
        
        amountBreakdown.put("packagePrice", mapping.getPackagePrice());
        amountBreakdown.put("paymentAmount", mapping.getPaymentAmount());
        
        // 관련 ERP 거래들의 금액 합계 (매핑 INCOME + REFUND/ADDITIONAL relatedEntityType)
        List<FinancialTransaction> relatedTransactions = loadMappingRelatedTransactions(tenantId, mappingId);

        // P1-2 (인벤토리 §G4, 2026-05-28): 환불 후 amount-info isConsistent 오탐 fix.
        // 환불은 transaction_type 별도 enum 부재로 EXPENSE + subcategory IN
        // ('CONSULTATION_REFUND','CONSULTATION_PARTIAL_REFUND') 로 표현 (ERP_AUTOMATION_DB_MEASUREMENT §M4).
        // Path B SSOT: relatedEntityType=CONSULTANT_CLIENT_MAPPING_REFUND 도 동일 합산.
        // erpTotalAmount = SUM(INCOME) - SUM(REFUND EXPENSE) 로 회계 사실과 정합.
        BigDecimal incomeSum = relatedTransactions.stream()
            .filter(t -> t.getTransactionType() == FinancialTransaction.TransactionType.INCOME)
            .map(FinancialTransaction::getAmount)
            .filter(java.util.Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal refundSum = relatedTransactions.stream()
            .filter(t -> t.getTransactionType() == FinancialTransaction.TransactionType.EXPENSE)
            .filter(t -> FinancialTransactionConstants.isRefundSubcategory(t.getSubcategory()))
            .map(FinancialTransaction::getAmount)
            .filter(java.util.Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalErpAmount = incomeSum.subtract(refundSum);

        amountBreakdown.put("erpIncomeAmount", incomeSum.longValue());
        amountBreakdown.put("erpRefundAmount", refundSum.longValue());
        amountBreakdown.put("erpTotalAmount", totalErpAmount.longValue());
        
        // 일관성 검사
        Long packagePrice = mapping.getPackagePrice();
        Long paymentAmount = mapping.getPaymentAmount();
        Long erpAmount = totalErpAmount.longValue();
        
        // 1. packagePrice와 ERP 금액 비교
        if (packagePrice != null && erpAmount > 0) {
            if (!packagePrice.equals(erpAmount)) {
                String reason = String.format("패키지 가격(%,d원)과 ERP 거래 금액(%,d원)이 일치하지 않습니다.", 
                    packagePrice, erpAmount);
                return new AmountConsistencyResult(false, reason, amountBreakdown, 
                    "ERP 거래를 수정하거나 패키지 가격을 확인하세요.");
            }
        }
        
        // 2. packagePrice와 paymentAmount 비교
        if (packagePrice != null && paymentAmount != null) {
            if (!packagePrice.equals(paymentAmount)) {
                long difference = Math.abs(packagePrice - paymentAmount);
                if (difference > packagePrice * 0.1) { // 10% 이상 차이
                    String reason = String.format("패키지 가격(%,d원)과 결제 금액(%,d원)의 차이가 큽니다. 차이: %,d원", 
                        packagePrice, paymentAmount, difference);
                    return new AmountConsistencyResult(false, reason, amountBreakdown, 
                        "금액을 다시 확인하고 정정하세요.");
                }
            }
        }
        
        return new AmountConsistencyResult(true, "모든 금액이 일관성 있게 관리되고 있습니다.", 
            amountBreakdown, "정상적으로 관리되고 있습니다.");
    }

    /**
     * 매핑 amount-info용 ERP 거래 조회 — INCOME·ADDITIONAL·REFUND·PARTIAL_REFUND relatedEntityType
     * + Path B {@code SHOP_ORDER_CONSULTATION}(relatedEntityId=주문 PK).
     *
     * @param tenantId  테넌트 ID
     * @param mappingId 매핑 ID
     * @return 비삭제 거래 목록
     */
    private List<FinancialTransaction> loadMappingRelatedTransactions(String tenantId, Long mappingId) {
        List<FinancialTransaction> related = new ArrayList<>(financialTransactionRepository
                .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeInAndIsDeletedFalse(
                        tenantId,
                        mappingId,
                        FinancialTransactionConstants.MAPPING_AMOUNT_INFO_RELATED_ENTITY_TYPES));
        if (tenantId != null && !tenantId.isBlank() && mappingId != null) {
            String partialRefundSeqPrefix =
                    FinancialTransactionConstants.RELATED_ENTITY_CONSULTANT_CLIENT_MAPPING_PARTIAL_REFUND_SEQ_PREFIX;
            List<FinancialTransaction> sequencedPartialRefunds = financialTransactionRepository
                    .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeStartingWithAndIsDeletedFalse(
                            tenantId, mappingId, partialRefundSeqPrefix);
            if (sequencedPartialRefunds != null) {
                related.addAll(sequencedPartialRefunds);
            }
        }
        if (tenantId == null || tenantId.isBlank() || mappingId == null || shopClientOrderLineRepository == null) {
            return related;
        }
        List<ShopClientOrderLine> lines = shopClientOrderLineRepository
                .findByTenantIdAndConsultantClientMappingIdInAndIsDeletedFalseOrderByIdDesc(
                        tenantId, List.of(mappingId));
        if (lines == null || lines.isEmpty()) {
            return related;
        }
        Set<Long> seenOrderIds = new HashSet<>();
        for (ShopClientOrderLine line : lines) {
            if (line == null || line.getClientOrder() == null || line.getClientOrder().getId() == null) {
                continue;
            }
            Long orderId = line.getClientOrder().getId();
            if (!seenOrderIds.add(orderId)) {
                continue;
            }
            related.addAll(financialTransactionRepository
                    .findByTenantIdAndRelatedEntityIdAndRelatedEntityTypeAndIsDeletedFalse(
                            tenantId,
                            orderId,
                            FinancialTransactionConstants.RELATED_ENTITY_SHOP_ORDER_CONSULTATION));
        }
        return related;
    }

    private static String toMappingStatusDisplay(ConsultantClientMapping.MappingStatus status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case PENDING_PAYMENT -> "결제 대기";
            case PAYMENT_CONFIRMED -> "결제 확인";
            case DEPOSIT_PENDING -> "입금 대기";
            case DEPOSIT_CONFIRMED -> "입금 확인";
            case ACTIVE -> "진행 중";
            case INACTIVE -> "비활성";
            case SUSPENDED -> "중단";
            case TERMINATED -> "종료";
            case CANCELLED -> "취소";
            case SESSIONS_EXHAUSTED -> "회기 소진";
        };
    }

    private static String toMappingPaymentStatusDisplay(ConsultantClientMapping.PaymentStatus status) {
        if (status == null) {
            return null;
        }
        return switch (status) {
            case PENDING -> "결제 대기";
            case CONFIRMED -> "확인됨";
            case PAY -> "결제 확인";
            case DEP -> "입금 확인";
            case APPROVED -> "승인됨";
            case REJECTED -> "거부";
            case REFUNDED -> "환불";
        };
    }
}
