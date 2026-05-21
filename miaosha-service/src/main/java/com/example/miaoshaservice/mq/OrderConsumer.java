package com.example.miaoshaservice.mq;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.dao.StockOrder;
import com.example.miaoshadao.mapper.StockMapper;
import com.example.miaoshadao.mapper.StockOrderMapper;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.yaml.snakeyaml.constructor.DuplicateKeyException;


import java.util.Map;
import java.util.concurrent.TimeUnit;


@Component
public class OrderConsumer {
    private static final String PENDING_KEY = "order:pending";
    private static final String STATUS_KEY_PREFIX = "order:status:";
    private static final String PAYLOAD_KEY_PREFIX = "order:payload:";
    private final ObjectMapper objectMapper = new ObjectMapper();
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderConsumer.class);

    private static final int FAIL_NUMBER=10;
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private StockMapper stockMapper;
    @Autowired
    private StockOrderMapper stockOrderMapper;
    @KafkaListener(topics = "order_redis", groupId = "miaosha-order-group")
    @Transactional
    public void handleOrder(String payload) {
        // 1) 解析 payload（reqId, sid, num）
        Map<String, String> m = parse(payload);
        String reqId = m.get("reqId");
        int sid = Integer.parseInt(m.get("sid"));
        int num = Integer.parseInt(m.get("num"));
        int userId = Integer.parseInt(m.get("userId"));
        // 2) 幂等判断：如果已处理过，直接 return
        String key = "order:done:" +m.get("reqId");
        // redis检查是否有这个订单，如果存在
        Boolean first = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 2, TimeUnit.DAYS);

        if (Boolean.FALSE.equals(first)) {
            LOGGER.info("该订单已存在");
            stringRedisTemplate.opsForSet().remove(PENDING_KEY, reqId);
            stringRedisTemplate.opsForSet().remove(PAYLOAD_KEY_PREFIX, reqId);
            return; // 已处理过，直接忽略
        }
        // 3) DB 更新库存（sale + num <= count）
        try{
            // 检查db是否可以更新库存并更新
            // 更新库存
            int updated = stockMapper.updateSaleWithLimit(sid, num,stockMapper.selectByPrimaryKey(sid).getVersion()); // sale + num <= count
            if (updated == 0) {
                // db没扣，且db 不足 但是redis扣了，回补库存
                back(sid,num);
                stringRedisTemplate.opsForValue().set("order:status:" + reqId, "FAIL",30, TimeUnit.MINUTES);
                stringRedisTemplate.opsForSet().remove(PENDING_KEY, reqId);
                stringRedisTemplate.delete(PAYLOAD_KEY_PREFIX + reqId);
                // 标记fail后要回退redis
                return;
            }
            // 4) 插入订单 创建订单，已经扣了库存。
            StockOrder order = new StockOrder();
            order.setSid(Integer.valueOf(m.get("sid")));
            order.setNum(Integer.valueOf(m.get("num")));
            order.setUserId(userId);
            Stock stock = stockMapper.selectByPrimaryKey(order.getSid());
            order.setName(stock.getName());
            order.setId(Long.valueOf(reqId));
            try {
                stockOrderMapper.insertSelective(order);
            }catch (DuplicateKeyException e){
                LOGGER.info("该订单已存在");
                stringRedisTemplate.opsForSet().remove(PENDING_KEY, reqId);
                stringRedisTemplate.delete(PAYLOAD_KEY_PREFIX + reqId);
                //已经创建过了订单。
                return;
            }
            // 5) 记录状态 success / fail
            LOGGER.info("消息队列落库成功，成功创建订单。");
            stringRedisTemplate.opsForValue().set("order:status:" + reqId, "SUCCESS",2, TimeUnit.DAYS);
            stringRedisTemplate.opsForSet().remove(PENDING_KEY, reqId);
            stringRedisTemplate.delete(PAYLOAD_KEY_PREFIX + reqId);
        }catch (Exception e){
            // db没扣，但是redis扣了，回补库存 标记订单失败。
            back(sid,num);
            stringRedisTemplate.opsForValue().set("order:status:" + reqId, "FAIL",30, TimeUnit.MINUTES);
            stringRedisTemplate.opsForSet().remove(PENDING_KEY, reqId);
            stringRedisTemplate.delete(PAYLOAD_KEY_PREFIX + reqId);
            throw e; // 让事务回滚
        }
    }

    private Map<String, String> parse(String payload) {
        try {
            return objectMapper.readValue(payload, new TypeReference<Map<String, String>>() {});
        } catch (Exception e) {
            throw new RuntimeException("Invalid payload: " + payload, e);
        }
    }

    private void back(int sid,int num){
        LOGGER.info("redis预扣库存成功，但db数据库库存不足，回滚redis库存");
        String stockKey = "stock_"+sid;
        String soldOutKey = "sold_out_" + sid;
        stringRedisTemplate.opsForValue().increment(stockKey, num);

        String val = stringRedisTemplate.opsForValue().get(stockKey);
        LOGGER.info("回滚redis库存后的库存："+val);
        stringRedisTemplate.delete(soldOutKey);
    }


}
