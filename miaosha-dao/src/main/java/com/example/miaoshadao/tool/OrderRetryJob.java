package com.example.miaoshadao.tool;

import com.example.miaoshadao.mapper.StockOrderMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.TimeUnit;

@Component
public class OrderRetryJob {
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderRetryJob.class);

    private static final String PENDING_KEY = "order:pending";
    private static final String STATUS_KEY_PREFIX = "order:status:";
    private static final String PAYLOAD_KEY_PREFIX = "order:payload:";

    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private StockOrderMapper stockOrderMapper;

    // 每 3 分钟扫描一次 超时重发kafka，预扣除订单成功，等待落库。
    @Scheduled(fixedDelay = 180_000)
    public void retryTimeoutOrders() {
        // 扫描待处理订单集合（可能包含超时订单）
        Set<String> pendingReqIds = stringRedisTemplate.opsForSet().members(PENDING_KEY);
        //如果为空不处理
        if (pendingReqIds == null || pendingReqIds.isEmpty()) {
            return;
        }
        // 进行处理超时订单
        for (String reqId : pendingReqIds) {
            String statusKey = STATUS_KEY_PREFIX + reqId;
            String status = stringRedisTemplate.opsForValue().get(statusKey);

            // 只处理超时（status 已过期或不存在）
            if (status != null) {
                continue;
            }
            // status==null，说明已经超时或者删除，检查是否已经落库

            // 已经落库？如果有订单则标记成功并移除 pending
            // 需要你在订单表中存 reqId（建议 req_id 唯一）
            int count = stockOrderMapper.countByReqId(Integer.valueOf(reqId));
            if (count > 0) {
                // 删除队列的信息
                stringRedisTemplate.opsForValue()
                        .set(statusKey, "SUCCESS", 2, TimeUnit.DAYS);
                stringRedisTemplate.opsForSet().remove(PENDING_KEY, reqId);
                stringRedisTemplate.delete(PAYLOAD_KEY_PREFIX + reqId);
                continue;
            }

            // 未落库：重发 Kafka
            String payload = stringRedisTemplate.opsForValue()
                    .get(PAYLOAD_KEY_PREFIX + reqId);
            if (payload == null) {
                LOGGER.warn("payload missing, reqId={}", reqId);
                // 未落库且没有payload了。
                stringRedisTemplate.opsForSet().remove(PENDING_KEY, reqId);
                continue;
            }
            // 重新设置消息发送
            kafkaTemplate.send("order_redis", payload);
            // 重新置为 WAIT 并刷新 TTL
            stringRedisTemplate.opsForValue()
                    .set(statusKey, "WAIT", 10, TimeUnit.MINUTES);
        }
    }
}
