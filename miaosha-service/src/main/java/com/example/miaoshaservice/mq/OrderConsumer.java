package com.example.miaoshaservice.mq;

import com.example.miaoshaservice.service.InventoryReservationService;
import com.example.miaoshaservice.service.OrderPersistenceService;
import com.example.miaoshaservice.service.OrderPersistenceService.Result;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class OrderConsumer {
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderConsumer.class);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final InventoryReservationService reservationService;
    private final OrderPersistenceService persistenceService;

    public OrderConsumer(InventoryReservationService reservationService,
                         OrderPersistenceService persistenceService) {
        this.reservationService = reservationService;
        this.persistenceService = persistenceService;
    }

    @KafkaListener(topics = "order_redis", groupId = "miaosha-order-group")
    public void handleOrder(String payload) {
        Map<String, String> message = parse(payload);
        long requestId = Long.parseLong(message.get("reqId"));
        int sid = Integer.parseInt(message.get("sid"));
        int num = Integer.parseInt(message.get("num"));
        int userId = Integer.parseInt(message.get("userId"));

        if (!reservationService.claim(requestId)) {
            LOGGER.info("订单不在可处理状态，忽略重复或已补偿消息, reqId={}", requestId);
            return;
        }

        try {
            Result result = persistenceService.persist(requestId, sid, num, userId);
            if (result == Result.CREATED || result == Result.ALREADY_EXISTS) {
                reservationService.complete(requestId);
                LOGGER.info("订单事务已提交并确认成功, reqId={}, result={}", requestId, result);
                return;
            }

            reservationService.fail(requestId, sid, num);
            LOGGER.warn("数据库无法完成订单，库存已幂等回补, reqId={}, result={}", requestId, result);
        } catch (DuplicateKeyException exception) {
            reservationService.complete(requestId);
            LOGGER.info("重复订单已按成功处理, reqId={}", requestId);
        } catch (RuntimeException exception) {
            reservationService.releaseForRetry(requestId);
            LOGGER.error("订单数据库事务失败，保留预留并等待重试, reqId={}", requestId, exception);
            throw exception;
        }
    }

    private Map<String, String> parse(String payload) {
        try {
            return objectMapper.readValue(payload, new TypeReference<Map<String, String>>() { });
        } catch (Exception exception) {
            throw new IllegalArgumentException("Invalid order payload: " + payload, exception);
        }
    }
}
