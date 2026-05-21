package com.example.miaoshadao.dao;


import java.io.Serializable;
import java.util.Date;

public class StockOrder implements Serializable {
    private static final long serialVersionUID = 1L;  // 建议添加版本号
    private Long id;

    private Integer sid;

    private String name;

    private Integer userId;

    private Date createTime;
    private Integer num;


    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Integer getSid() {
        return sid;
    }

    public void setSid(Integer sid) {
        this.sid = sid;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name == null ? null : name.trim();
    }

    public Date getCreateTime() {
        return createTime;
    }

    public void setCreateTime(Date createTime) {
        this.createTime = createTime;
    }

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public void setNum(Integer num){
        this.num = num;
    }

    public Integer getNum(){

        return num;
    }
    @Override
    public String toString() {
        return getClass().getSimpleName() +
                " [" +
                "Hash = " + hashCode() +
                ", id=" + id +
                ", sid=" + sid +
                ", name=" + name +
                ", createTime=" + createTime +
                ", num=" + num +
                ", userId=" + userId +
                "]";
    }
}
