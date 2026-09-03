package com.example.miaoshaservice.job;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.mapper.StockMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class StockWarmupRunner implements CommandLineRunner {
    private static final Logger LOGGER = LoggerFactory.getLogger(StockWarmupRunner.class);
    private final StockMapper stockMapper;
    private final StringRedisTemplate redisTemplate;

    public StockWarmupRunner(StockMapper stockMapper, StringRedisTemplate redisTemplate) {
        this.stockMapper = stockMapper;
        this.redisTemplate = redisTemplate;
    }

    @Override
    public void run(String... args) {
        List<Stock> stocks = stockMapper.selectAll();
        for (Stock stock : stocks) {
            String maintenanceKey = "stock:maintenance:" + stock.getId();
            Boolean locked = redisTemplate.opsForValue().setIfAbsent(maintenanceKey, "1", 30, TimeUnit.SECONDS);
            if (!Boolean.TRUE.equals(locked)) {
                continue;
            }
            try {
                Long pending = redisTemplate.opsForSet().size("order:pending");
                if (pending != null && pending > 0) {
                    LOGGER.warn("检测到 {} 个在途订单，跳过商品 {} 的库存预热", pending, stock.getId());
                    continue;
                }
                Stock latest = stockMapper.selectByPrimaryKey(stock.getId());
                int available = latest.getCount() - latest.getSale();
                redisTemplate.opsForValue().set("stock_" + stock.getId(), String.valueOf(available));
                if (available > 0) {
                    redisTemplate.delete("sold_out_" + stock.getId());
                } else {
                    redisTemplate.opsForValue().set("sold_out_" + stock.getId(), "1");
                }
            } finally {
                redisTemplate.delete(maintenanceKey);
            }
        }
    }
}
