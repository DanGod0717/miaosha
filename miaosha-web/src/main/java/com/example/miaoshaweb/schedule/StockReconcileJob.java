package com.example.miaoshaweb.schedule;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshaservice.mq.OrderConsumer;
import com.example.miaoshaservice.service.StockService;
import org.checkerframework.checker.units.qual.A;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class StockReconcileJob {
    private static final Logger LOGGER = LoggerFactory.getLogger(StockReconcileJob.class);
    @Autowired
    private StockService stockService;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Scheduled(fixedDelay = 6000000)
    public void reconcile() {
        LOGGER.info("定时任务更新");

        String pendingKey = "order:pending";
        Long pending = stringRedisTemplate.opsForSet().size(pendingKey);
        if (pending != null && pending > 0 && pending<=10) {
            LOGGER.info("有在途订单({})，跳过本次对账", pending);
            return;
        }

        List<Stock> stocks = stockService.getListStock();
        for (Stock s : stocks) {
            int sid = s.getId();
            String stockKey = "stock_" + sid;
            String soldOutKey = "sold_out_" + sid;

            Stock dbStock = stockService.getStockByIdPes(sid);
            int available = dbStock.getCount() - dbStock.getSale();
            stringRedisTemplate.opsForValue().set(stockKey, String.valueOf(available));
            if (available > 0) {
                stringRedisTemplate.delete(soldOutKey);
            }
        }
    }

}
