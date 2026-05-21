package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.mapper.StockMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import javax.swing.plaf.synth.SynthOptionPaneUI;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@Service
public class StockServiceImpl implements StockService {
    private static final Logger LOGGER = LoggerFactory.getLogger(StockServiceImpl.class);

    @Autowired
    private StockMapper stockMapper;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private static final String LUA = "if redis.call('exists', KEYS[2]) == 1 then return -1 end "
            + "local stock = tonumber(redis.call('get', KEYS[1]) or '0') "
            + "local num = tonumber(ARGV[1]) "
            + "if stock < num then redis.call('set', KEYS[2], 1) return 0 end "
            + "redis.call('decrby', KEYS[1], num) return 1";
    // 预扣库存
    @Override
    public int preDeductStock(int sid,int num){
        // 原子性
        DefaultRedisScript<Long> redisScript = new DefaultRedisScript<>();
        redisScript.setScriptText(LUA);
        redisScript.setResultType(Long.class);

        String stockKey = "stock_" + sid;
        String soldOutKey = "sold_out_" + sid;
        String val = stringRedisTemplate.opsForValue().get(stockKey);
        LOGGER.info("预扣库存前，当前库存 stockKey=[{}], val=[{}]", stockKey, val);
        Long res = stringRedisTemplate.execute(redisScript, Arrays.asList(stockKey, soldOutKey), String.valueOf(num));
        val = stringRedisTemplate.opsForValue().get(stockKey);
        LOGGER.info("预扣库存后 stockKey=[{}], val=[{}]", stockKey, val);
        return res == null ? -2 : res.intValue(); // -2 表示未知错误
    }

    @Override
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
    public int updateStockCount(int sid,int count,int opt) {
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
        if (stockCount -stock.getSale()> 0) {
            stringRedisTemplate.delete("sold_out_" + sid);
        }else if(stockCount -stock.getSale() == 0){
            stringRedisTemplate.opsForValue().set("sold_out_" + sid,"1");
        }

        stringRedisTemplate.opsForValue().set("stock_" + sid, String.valueOf(stockCount-stock.getSale()));
        return  stockCount - stock.getSale();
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
