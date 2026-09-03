package com.example.miaoshaservice.job;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshaservice.service.StockService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class StockReconcileJob {
    private static final Logger LOGGER = LoggerFactory.getLogger(StockReconcileJob.class);
    private final StockService stockService;
    private final StringRedisTemplate redisTemplate;

    public StockReconcileJob(StockService stockService, StringRedisTemplate redisTemplate) {
        this.stockService = stockService;
        this.redisTemplate = redisTemplate;
    }

    @Scheduled(fixedDelay = 60_000)
    public void reconcile() {
        List<Stock> stocks = stockService.getListStock();
        for (Stock stock : stocks) {
            String maintenanceKey = "stock:maintenance:" + stock.getId();
            Boolean locked = redisTemplate.opsForValue().setIfAbsent(maintenanceKey, "1", 30, TimeUnit.SECONDS);
            if (!Boolean.TRUE.equals(locked)) {
                continue;
            }
            try {
                Long pending = redisTemplate.opsForSet().size("order:pending");
                if (pending != null && pending > 0) {
                    LOGGER.info("存在 {} 个在途订单，跳过商品 {} 的库存对账", pending, stock.getId());
                    continue;
                }
                Stock latest = stockService.getStockById(stock.getId());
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
