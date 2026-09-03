package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.StockOrder;

import java.util.List;

public interface OrderService {
//    /**
//     * 创建错误订单
//     * @param sid
//     *  库存ID
//     * @return
//     *  订单ID
//     */
//    public int createWrongOrder(int sid);

    public int createOptimisticOrder(int sid,int num) ;

    public  int createPessimisticOrder(int sid, int num);

    public long createOrderByRedisMg(int sid, int num, int userId, String verifyHash) throws Exception;

    public StockOrder selectOrder(long reqId,int userId);

    List<StockOrder> selectRecentOrders(int limit);
}
