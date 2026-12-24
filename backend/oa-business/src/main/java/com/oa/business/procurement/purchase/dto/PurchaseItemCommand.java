package com.oa.business.procurement.purchase.dto;

import java.math.BigDecimal;

/**
 * 采购明细提交命令（业务层入参，已脱离 Web 层）。
 */
public record PurchaseItemCommand(
        String itemName,
        String specification,
        String unit,
        BigDecimal quantity,
        BigDecimal unitPrice,
        String remark) {
}