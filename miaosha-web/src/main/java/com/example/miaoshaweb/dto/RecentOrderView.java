package com.example.miaoshaweb.dto;

import com.example.miaoshadao.dao.StockOrder;

import java.util.Date;

public class RecentOrderView {
    private final String requestId;
    private final Integer userId;
    private final Integer sid;
    private final String name;
    private final Integer num;
    private final Date createTime;
    private final String status;

    public RecentOrderView(StockOrder order) {
        this.requestId = String.valueOf(order.getId());
        this.userId = order.getUserId();
        this.sid = order.getSid();
        this.name = order.getName();
        this.num = order.getNum();
        this.createTime = order.getCreateTime();
        this.status = "SUCCESS";
    }

    public String getRequestId() { return requestId; }
    public Integer getUserId() { return userId; }
    public Integer getSid() { return sid; }
    public String getName() { return name; }
    public Integer getNum() { return num; }
    public Date getCreateTime() { return createTime; }
    public String getStatus() { return status; }
}
