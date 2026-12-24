package com.oa.business.procurement.purchase.dto;

import java.math.BigDecimal;

/**
 * 采购明细展示视图。
 */
public record PurchaseItemView(
        Long id,
        String itemName,
        String specification,
        String unit,
        BigDecimal quantity,
        BigDecimal unitPrice,
        BigDecimal amount,
        String remark) {
}