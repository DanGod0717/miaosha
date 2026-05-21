package com.example.miaoshadao.tool;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.mapper.StockMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.security.PublicKey;
import java.util.List;

@Component
public class StockWarmupRunner implements CommandLineRunner{
    private final StockMapper stockMapper;

    private final StringRedisTemplate stringRedisTemplate;

    public StockWarmupRunner(StockMapper stockMapper, StringRedisTemplate stringRedisTemplate) {
        this.stockMapper = stockMapper;
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public void run(String... args) {
        // 这里需要一个查询所有库存的方法
        List<Stock> stocks = stockMapper.selectAll();
        for (Stock s : stocks) {
            String stockKey = "stock_" + s.getId();
            // 写入剩余库存：count - sale（或直接 count，按你的业务定义）
            int remain = s.getCount() - s.getSale();
            stringRedisTemplate.opsForValue().set(stockKey, String.valueOf(remain));
        }
    }
}
