package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.dao.StockOrder;
import com.example.miaoshadao.mapper.StockMapper;
import com.example.miaoshadao.mapper.StockOrderMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderPersistenceService {
    public enum Result { CREATED, ALREADY_EXISTS, OUT_OF_STOCK, PRODUCT_MISSING }

    private final StockMapper stockMapper;
    private final StockOrderMapper orderMapper;

    public OrderPersistenceService(StockMapper stockMapper, StockOrderMapper orderMapper) {
        this.stockMapper = stockMapper;
        this.orderMapper = orderMapper;
    }

    @Transactional(rollbackFor = Exception.class)
    public Result persist(long requestId, int sid, int num, int userId) {
        if (orderMapper.selectByPrimaryKey(requestId) != null) {
            return Result.ALREADY_EXISTS;
        }

        Stock stock = stockMapper.selectByPrimaryKey(sid);
        if (stock == null) {
            return Result.PRODUCT_MISSING;
        }

        int updated = stockMapper.updateSaleWithLimit(sid, num);
        if (updated == 0) {
            return Result.OUT_OF_STOCK;
        }

        StockOrder order = new StockOrder();
        order.setId(requestId);
        order.setSid(sid);
        order.setNum(num);
        order.setUserId(userId);
        order.setName(stock.getName());
        orderMapper.insertSelective(order);
        return Result.CREATED;
    }
}
