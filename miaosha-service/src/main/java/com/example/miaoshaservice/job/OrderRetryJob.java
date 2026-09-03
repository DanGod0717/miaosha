package com.example.miaoshaservice.job;

import com.example.miaoshadao.mapper.StockOrderMapper;
import com.example.miaoshaservice.service.InventoryReservationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
    private static final String STATUS_PREFIX = "order:status:";
    private static final String PAYLOAD_PREFIX = "order:payload:";

    private final StringRedisTemplate redisTemplate;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final StockOrderMapper orderMapper;
    private final InventoryReservationService reservationService;

    public OrderRetryJob(StringRedisTemplate redisTemplate,
                         KafkaTemplate<String, String> kafkaTemplate,
                         StockOrderMapper orderMapper,
                         InventoryReservationService reservationService) {
        this.redisTemplate = redisTemplate;
        this.kafkaTemplate = kafkaTemplate;
        this.orderMapper = orderMapper;
        this.reservationService = reservationService;
    }

    @Scheduled(fixedDelay = 180_000)
    public void retryTimeoutOrders() {
        Set<String> pendingRequestIds = redisTemplate.opsForSet().members(PENDING_KEY);
        if (pendingRequestIds == null || pendingRequestIds.isEmpty()) {
            return;
        }

        for (String value : pendingRequestIds) {
            long requestId;
            try {
                requestId = Long.parseLong(value);
            } catch (NumberFormatException exception) {
                redisTemplate.opsForSet().remove(PENDING_KEY, value);
                continue;
            }

            String statusKey = STATUS_PREFIX + requestId;
            String status = redisTemplate.opsForValue().get(statusKey);
            if ("SUCCESS".equals(status) || "FAIL".equals(status)) {
                cleanup(requestId);
                continue;
            }
            if (status != null) {
                continue;
            }

            if (orderMapper.countByReqId(requestId) > 0) {
                reservationService.complete(requestId);
                continue;
            }

            String payload = redisTemplate.opsForValue().get(PAYLOAD_PREFIX + requestId);
            if (payload == null) {
                LOGGER.error("订单预留缺少消息内容，移出待处理集合并交给库存对账恢复, reqId={}", requestId);
                cleanup(requestId);
                continue;
            }

            redisTemplate.opsForValue().set(statusKey, "WAIT", 10, TimeUnit.MINUTES);
            kafkaTemplate.send("order_redis", String.valueOf(requestId), payload);
            LOGGER.warn("重新发送超时订单, reqId={}", requestId);
        }
    }

    private void cleanup(long requestId) {
        redisTemplate.opsForSet().remove(PENDING_KEY, String.valueOf(requestId));
        redisTemplate.delete(PAYLOAD_PREFIX + requestId);
    }
}
