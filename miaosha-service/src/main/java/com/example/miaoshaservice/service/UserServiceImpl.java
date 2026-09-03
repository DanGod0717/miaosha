package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.dao.User;
import com.example.miaoshadao.mapper.UserMapper;
import com.example.miaoshadao.tool.CacheKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class UserServiceImpl implements UserService {
    private static final Logger LOGGER = LoggerFactory.getLogger(UserServiceImpl.class);
    private static final Integer ALLOW_COUNT = 10;
    private final UserMapper userMapper;
    private final StockService stockService;
    private final StringRedisTemplate stringRedisTemplate;
    private final String seckillHashSecret;

    public UserServiceImpl(UserMapper userMapper,
                           StockService stockService,
                           StringRedisTemplate stringRedisTemplate,
                           @Value("${seckill.hash.secret}") String seckillHashSecret) {
        this.userMapper = userMapper;
        this.stockService = stockService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.seckillHashSecret = seckillHashSecret;
    }
    @Override
    public User getUserById(Integer id) {
        return userMapper.selectByPrimaryKey(id);
    }
    @Override
    public String getVerifyHash(Integer sid, Integer userId) throws Exception {
        LOGGER.info("自行检查是否在抢购时间内");

        User user = userMapper.selectByPrimaryKey(userId);
        if (user == null) {
            LOGGER.warn("用户不存在，userId=[{}]", userId);
            throw new Exception("用户不存在");
        }
        LOGGER.info("用户信息：[{}]", user.toString());

        Stock stock = stockService.getStockById(sid);
        if (stock == null) {
            LOGGER.warn("商品不存在，sid=[{}]", sid);
            throw new Exception("商品不存在");
        }
        LOGGER.info("商品信息：[{}]", stock.toString());

        // 生成hash
        // 将hash和用户商品信息存入redis，设置过期时间为60秒
        return  generateHash(sid, userId);
    }

    @Override
    public boolean parseHash(int sid, int userId, String verifyHash) {
        if (verifyHash == null || verifyHash.isEmpty()) {
            return false;
        }
        String hashKey = "Salt_" + sid + "_" + userId;
        String hashValue = stringRedisTemplate.opsForValue().get(hashKey);
        if (hashValue == null) {
            return false;
        }
        String[] parts = hashValue.split("\\|");
        if (parts.length != 3) {
            return false;
        }
        String sign = parts[0];
        String nonce = parts[1];
        long timestamp = Long.parseLong(parts[2]);

        // 验证hash是否过期
        if (System.currentTimeMillis() - timestamp > 60 * 1000) {
            return false;
        }

        // 验证hash是否正确
        String data = sid + ":" + userId + ":" + nonce + ":" + timestamp;
        String expectedSign = hmacSha256Hex(seckillHashSecret, data);
        return MessageDigest.isEqual(hashValue.getBytes(StandardCharsets.UTF_8), verifyHash.getBytes(StandardCharsets.UTF_8))
                && MessageDigest.isEqual(expectedSign.getBytes(StandardCharsets.UTF_8), sign.getBytes(StandardCharsets.UTF_8));
    }

    // 生成hash
    @Override
    public String generateHash(Integer sid, Integer userId) {
        String nonce =  UUID.randomUUID().toString().replace("-", "");
        long now = System.currentTimeMillis();

        String data = sid + ":" + userId + ":" + nonce + ":" + now;
        String sign = hmacSha256Hex(seckillHashSecret, data);

        String hashKey = "Salt_" + sid + "_" + userId;
        String hashValue = sign + "|" + nonce + "|" + now;
        stringRedisTemplate.opsForValue().set(hashKey, hashValue, 60, TimeUnit.SECONDS);
        return hashValue;
    }

    @Override
    public int addUserCount(Integer userId) {
        String limitKey = CacheKey.LIMIT_KEY.getKey() + "_" + userId;
        Long count = stringRedisTemplate.opsForValue().increment(limitKey);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(limitKey, 1, TimeUnit.HOURS);
        }
        return count == null ? 0 : count.intValue();
    }

    @Override
    public boolean getUserIsBanned(Integer userId) {
        String limitKey = CacheKey.LIMIT_KEY.getKey() + "_" + userId;
        String limitValue = stringRedisTemplate.opsForValue().get(limitKey);
        if (limitValue == null) {
            LOGGER.error("该用户没有访问申请验证值记录，疑似异常");
            return true;
        }
        int limit = Integer.parseInt(limitValue);
        return limit > ALLOW_COUNT; // 超过5次访问，认为用户被封禁
    }


    public static String hmacSha256Hex(String secret, String data) {
         try {
             javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
             javax.crypto.spec.SecretKeySpec secretKeySpec = new javax.crypto.spec.SecretKeySpec(secret.getBytes(), "HmacSHA256");
             mac.init(secretKeySpec);
             byte[] hashBytes = mac.doFinal(data.getBytes());
             return bytesToHex(hashBytes);
         } catch (Exception e) {
             throw new RuntimeException("Failed to calculate HMAC-SHA256", e);
         }
     }

     private static String bytesToHex(byte[] bytes) {
         StringBuilder hexString = new StringBuilder();
         for (byte b : bytes) {
             String hex = Integer.toHexString(0xff & b);
             if (hex.length() == 1) hexString.append('0');
             hexString.append(hex);
         }
         return hexString.toString();
     }
}
