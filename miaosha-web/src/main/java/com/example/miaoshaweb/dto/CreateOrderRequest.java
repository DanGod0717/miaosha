package com.example.miaoshaweb.dto;

public class CreateOrderRequest {
    private Integer sid;
    private Integer num;
    private Integer userId;
    private String verifyHash;

    public Integer getSid() { return sid; }
    public void setSid(Integer sid) { this.sid = sid; }
    public Integer getNum() { return num; }
    public void setNum(Integer num) { this.num = num; }
    public Integer getUserId() { return userId; }
    public void setUserId(Integer userId) { this.userId = userId; }
    public String getVerifyHash() { return verifyHash; }
    public void setVerifyHash(String verifyHash) { this.verifyHash = verifyHash; }
}
