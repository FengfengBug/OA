package com.oa.business.procurement.purchase.dto;

import java.util.List;

/**
 * 采购申请提交命令。
 */
public record PurchaseApplyCommand(String title, String remark, List<PurchaseItemCommand> items) {
}