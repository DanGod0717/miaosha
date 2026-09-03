package com.example.miaoshaweb.dto;

import com.example.miaoshadao.dao.StockOrder;

public class OrderStatusView {
    private final String status;
    private final String requestId;
    private final StockOrder order;

    public OrderStatusView(String status, String requestId, StockOrder order) {
        this.status = status;
        this.requestId = requestId;
        this.order = order;
    }

    public String getStatus() { return status; }
    public String getRequestId() { return requestId; }
    public StockOrder getOrder() { return order; }
}
