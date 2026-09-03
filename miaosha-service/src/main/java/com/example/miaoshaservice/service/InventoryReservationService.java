package com.example.miaoshaservice.service;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

import java.util.Arrays;

@Service
public class InventoryReservationService {
    private static final long WAIT_TTL_SECONDS = 600;
    private static final long RESULT_TTL_SECONDS = 172800;
    private static final String PENDING_KEY = "order:pending";

    private static final DefaultRedisScript<Long> RESERVE_SCRIPT = script(
            "if redis.call('exists', KEYS[6]) == 1 then return -3 end " +
            "if redis.call('exists', KEYS[2]) == 1 then return -1 end " +
            "local stock = tonumber(redis.call('get', KEYS[1]) or '-1') " +
            "local num = tonumber(ARGV[1]) " +
            "if stock < 0 then return -2 end " +
            "if stock < num then " +
            "  if stock <= 0 then redis.call('set', KEYS[2], '1') end " +
            "  return 0 " +
            "end " +
            "redis.call('decrby', KEYS[1], num) " +
            "redis.call('set', KEYS[3], 'WAIT', 'EX', ARGV[4]) " +
            "redis.call('set', KEYS[4], ARGV[2], 'EX', ARGV[5]) " +
            "redis.call('sadd', KEYS[5], ARGV[3]) " +
            "return 1");

    private static final DefaultRedisScript<Long> CLAIM_SCRIPT = script(
            "local status = redis.call('get', KEYS[1]) " +
            "if status == 'WAIT' or status == 'PROCESSING' then " +
            "  redis.call('set', KEYS[1], 'PROCESSING', 'EX', ARGV[1]) " +
            "  return 1 " +
            "end " +
            "return 0");

    private static final DefaultRedisScript<Long> COMPLETE_SCRIPT = script(
            "local status = redis.call('get', KEYS[1]) " +
            "if not status or status == 'PROCESSING' or status == 'WAIT' then " +
            "  redis.call('set', KEYS[1], 'SUCCESS', 'EX', ARGV[2]) " +
            "  redis.call('srem', KEYS[2], ARGV[1]) " +
            "  redis.call('del', KEYS[3]) " +
            "  return 1 " +
            "end " +
            "return 0");

    private static final DefaultRedisScript<Long> FAIL_SCRIPT = script(
            "local status = redis.call('get', KEYS[1]) " +
            "if status == 'WAIT' or status == 'PROCESSING' then " +
            "  redis.call('incrby', KEYS[2], ARGV[2]) " +
            "  redis.call('del', KEYS[3]) " +
            "  redis.call('set', KEYS[1], 'FAIL', 'EX', ARGV[3]) " +
            "  redis.call('srem', KEYS[4], ARGV[1]) " +
            "  redis.call('del', KEYS[5]) " +
            "  return 1 " +
            "end " +
            "return 0");

    private static final DefaultRedisScript<Long> RETRY_SCRIPT = script(
            "local status = redis.call('get', KEYS[1]) " +
            "if status == 'PROCESSING' then " +
            "  redis.call('set', KEYS[1], 'WAIT', 'EX', ARGV[1]) " +
            "  return 1 " +
            "end " +
            "return 0");

    private final StringRedisTemplate redisTemplate;

    public InventoryReservationService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public int reserve(int sid, int num, long requestId, String payload) {
        Long result = redisTemplate.execute(
                RESERVE_SCRIPT,
                Arrays.asList(stockKey(sid), soldOutKey(sid), statusKey(requestId), payloadKey(requestId), PENDING_KEY,
                        "stock:maintenance:" + sid),
                String.valueOf(num), payload, String.valueOf(requestId),
                String.valueOf(WAIT_TTL_SECONDS), String.valueOf(RESULT_TTL_SECONDS));
        return result == null ? -2 : result.intValue();
    }

    public boolean claim(long requestId) {
        Long result = redisTemplate.execute(CLAIM_SCRIPT,
                Arrays.asList(statusKey(requestId)), String.valueOf(WAIT_TTL_SECONDS));
        return Long.valueOf(1L).equals(result);
    }

    public void complete(long requestId) {
        redisTemplate.execute(COMPLETE_SCRIPT,
                Arrays.asList(statusKey(requestId), PENDING_KEY, payloadKey(requestId)),
                String.valueOf(requestId), String.valueOf(RESULT_TTL_SECONDS));
    }

    public boolean fail(long requestId, int sid, int num) {
        Long result = redisTemplate.execute(FAIL_SCRIPT,
                Arrays.asList(statusKey(requestId), stockKey(sid), soldOutKey(sid), PENDING_KEY, payloadKey(requestId)),
                String.valueOf(requestId), String.valueOf(num), String.valueOf(RESULT_TTL_SECONDS));
        return Long.valueOf(1L).equals(result);
    }

    public void releaseForRetry(long requestId) {
        redisTemplate.execute(RETRY_SCRIPT,
                Arrays.asList(statusKey(requestId)), String.valueOf(WAIT_TTL_SECONDS));
    }

    private static DefaultRedisScript<Long> script(String source) {
        DefaultRedisScript<Long> script = new DefaultRedisScript<>();
        script.setScriptText(source);
        script.setResultType(Long.class);
        return script;
    }

    private String stockKey(int sid) { return "stock_" + sid; }
    private String soldOutKey(int sid) { return "sold_out_" + sid; }
    private String statusKey(long requestId) { return "order:status:" + requestId; }
    private String payloadKey(long requestId) { return "order:payload:" + requestId; }
}
