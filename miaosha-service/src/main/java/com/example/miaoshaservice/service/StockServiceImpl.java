package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.mapper.StockMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class StockServiceImpl implements StockService {
    private static final Logger LOGGER = LoggerFactory.getLogger(StockServiceImpl.class);

    private final StockMapper stockMapper;
    private final StringRedisTemplate stringRedisTemplate;

    public StockServiceImpl(StockMapper stockMapper, StringRedisTemplate stringRedisTemplate) {
        this.stockMapper = stockMapper;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
    public int updateStockCount(int sid,int count,int opt) {
        String maintenanceKey = "stock:maintenance:" + sid;
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(maintenanceKey, "1", 30, TimeUnit.SECONDS);
        if (!Boolean.TRUE.equals(locked)) {
            throw new IllegalStateException("库存正在调整，请稍后重试");
        }
        Long pending = stringRedisTemplate.opsForSet().size("order:pending");
        if (pending != null && pending > 0) {
            stringRedisTemplate.delete(maintenanceKey);
            throw new IllegalStateException("存在待处理订单，暂时不能调整库存");
        }

        Stock stock = getStockByIdPes(sid);
        if(stock == null){
            throw new RuntimeException("商品不存在");
        }
        int stockCount = stock.getCount();
        if(opt==1){
            stockCount = stockCount +count;
            stock.setCount(stockCount);
        }else if(opt == -1){
            stockCount = stockCount - count;
            stock.setCount(Math.max(stockCount, 0));
        }else{
            throw new RuntimeException("非法操作");
        }

        if (stockCount < stock.getSale()){
            throw new RuntimeException("库存小于售卖量，无法修改库存");
        }
        stockMapper.updateByPrimaryKeySelective(stock);
        final int available = stockCount - stock.getSale();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                stringRedisTemplate.opsForValue().set("stock_" + sid, String.valueOf(available));
                if (available > 0) {
                    stringRedisTemplate.delete("sold_out_" + sid);
                } else {
                    stringRedisTemplate.opsForValue().set("sold_out_" + sid, "1");
                }
            }

            @Override
            public void afterCompletion(int status) {
                stringRedisTemplate.delete(maintenanceKey);
            }
        });
        return available;
    }

    @Override
    public List<Stock> getListStock() {
        return stockMapper.selectAll();
    }

    @Override
    public Stock getStockById(int sid) {
        Stock stock = stockMapper.selectByPrimaryKey(sid);
        return stock;
    }

    @Override
    public int updateStock(Stock stock) {
        return stockMapper.updateByPrimaryKeySelective(stock);
    }

    @Override
    public int updateStockByOptimistic(Stock stock,int num) {
        return stockMapper.updateByOptimistic(stock.getId(),stock.getSale(),num);
    }

    @Override
    public int updateStockByPessimistic(Stock stock,int num) {
        return stockMapper.updateByPessimistic(stock.getId(),stock.getSale(),num);
    }

    @Override
    public Stock getStockByIdPes(int sid){
        Stock stock = stockMapper.selectByPrimaryKeyForUpdate(sid);
        return stock;
    }
}
