package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.dao.StockOrder;
import com.example.miaoshadao.dao.User;
import com.example.miaoshadao.mapper.StockOrderMapper;
import com.example.miaoshadao.tool.CacheKey;
import com.example.miaoshadao.tool.SnowflakeIdWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.annotation.AliasFor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.concurrent.ListenableFuture;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class OrderServiceImpl implements  OrderService{
    // 调度器
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor();
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderServiceImpl.class);
    @Autowired
    private StringRedisTemplate stringRedisTemplate;
    @Autowired
    private StockService stockService;
    @Autowired
    private  StockOrderMapper   orderMapper;
    @Autowired
    private UserService userService;
    // 乐观锁进行售卖
    @Autowired
    private SnowflakeIdWorker snowflakeIdWorker;

    @Autowired
    KafkaTemplate<String, String> kafkaTemplate;
    @Autowired
    private RedisTemplate<Object, Object> redisTemplate;
//    @Override
//    public int createWrongOrder(int sid) {
//        // 检查库存
//        Stock stock = checkStock(sid);
//        // 售卖+1
//        saleStock(stock);
//        // 创建订单
//        int id = createOrder(stock);
//        return id;
//    }

    @Override
    public int createOptimisticOrder(int sid,int num) {
        // 乐观更新
        Stock stock = saleStockOptimistic(sid,num);
        // 创建订单
        int id = createOrder(stock,num);
        return id;
    }
    @Transactional(rollbackFor = Exception.class, propagation = Propagation.REQUIRED)
    @Override
    public int createPessimisticOrder(int sid, int num) {
        //悲观锁更新库存
        LOGGER.info("查询数据库，尝试更新库存");
        Stock stock = checkStockPessimistic(sid,num);
        int count = stockService.updateStockByPessimistic(stock,num);
        if (count == 0){
            throw new RuntimeException("并发更新库存失败，version不匹配") ;
        }
        int id = createOrder(stock,num);
        return id;
    }

    @Override
    public long createOrderByRedisMg(int sid, int num,int userId, String verifyHash) throws Exception {
        LOGGER.info("请自行验证是否在抢购时间内,假设此处验证成功");

        // 验证hash值合法性
        boolean flag = userService.parseHash(sid, userId, verifyHash);
        if (!flag) {
            throw new Exception("hash值与Redis中不符合");
        }
        LOGGER.info("验证hash值合法性成功");
        User user = userService.getUserById(userId);
        if (user == null) {
            throw new Exception("用户不存在");
        }
        LOGGER.info("用户信息验证成功：[{}]", user.toString());

        // 检查商品合法性
        Stock stock = stockService.getStockById(sid);
        if (stock == null) {
            throw new Exception("商品不存在");
        }
        LOGGER.info("商品信息验证成功：[{}]", stock.toString());

        // redis
        LOGGER.info("Redis开始预扣库存");
        int res = stockService.preDeductStock(sid,num);
        if (res == -2){
            throw new RuntimeException("未知错误");
        }else if(res == -1) {
            throw new RuntimeException("商品售罄");
        }else if(res == 0){
            throw new RuntimeException("库存不足");
        }
        //预扣成功
        LOGGER.info("Redis预扣库存成功");
        // 消息队列
        long reqId = snowflakeIdWorker.nextId();
        String payload = buildJson(reqId,sid,num,userId);
        // 写进redis，并且写进消息队列，order订单状体为wait。
        stringRedisTemplate.opsForValue().set("order:status:" + reqId, "WAIT",10,TimeUnit.MINUTES);
        // 存 payload，供超时重发使用
        stringRedisTemplate.opsForValue().set("order:payload:" + reqId, payload);
        // 加入待处理集合
        stringRedisTemplate.opsForSet().add("order:pending", String.valueOf(reqId));

        // 发送消息到Kafka，异步处理订单创建
        AtomicInteger retry = new AtomicInteger(0);
        int maxRetry = 10;
        sendWithRetry(payload,reqId,sid,num,retry,maxRetry);
        return reqId;
    }

    @Override
    public StockOrder selectOrder(long reqId, int userId) {
        String orderKey = "order:cache:" + reqId;
        StockOrder cached = (StockOrder) redisTemplate.opsForValue().get(orderKey);
        if (cached != null) {
            if (userId != cached.getUserId()) throw new RuntimeException("没权限访问订单");
            return cached;
        }

        StockOrder order = orderMapper.selectByPrimaryKey(reqId);
        if (order == null) {
            throw new RuntimeException("no order found");
        }
        if(userId!=order.getUserId()){
            throw new RuntimeException("没权限访问订单");
        }
        redisTemplate.opsForValue().set(orderKey, order, 10, TimeUnit.MINUTES);
        return order;
    }

    // 发送消息 如果发送失败重发三次。否则判定该订单失败
    private void sendWithRetry(String payload, long reqId, int sid, int num,
                               AtomicInteger retry, int maxRetry) {
        ListenableFuture<SendResult<String, String>> future =
                kafkaTemplate.send("order_redis", payload);

        future.addCallback(
                result -> LOGGER.info("Kafka send success, reqId={}", reqId),
                ex -> {
                    int times = retry.incrementAndGet();
                    if (times <= maxRetry) {
                        LOGGER.warn("Kafka send failed, retry {} for reqId={}", times, reqId, ex);
                        long delayMs = 200L * times; // 简单退避
                        scheduler.schedule(
                                () -> sendWithRetry(payload, reqId, sid, num, retry, maxRetry),
                                delayMs,
                                TimeUnit.MILLISECONDS
                        );
                    } else {
                        LOGGER.error("Kafka send failed permanently, reqId={}", reqId, ex);
                        stringRedisTemplate.opsForValue()
                                .set("order:status:" + reqId, "FAIL", 2, TimeUnit.DAYS);
                        back(sid, num);
                    }
                }
        );

    }
    private Stock checkStockPessimistic(int sid,int num){
        if(num <= 0){
            throw new IllegalArgumentException("num must be positive");
        }
        Stock stock = stockService.getStockByIdPes(sid);
        if(stock == null){
            throw new IllegalArgumentException("商品不存在");
        }
        int expectSale = stock.getSale() +num;
        if(expectSale>stock.getCount()) {
            throw new RuntimeException("库存不足");
        }
        return stock;
    }

    private Stock saleStockOptimistic(int sid,int num) {
        LOGGER.info("查询数据库，尝试更新库存");
        // 检查库存是否够，不够会报错不再进行下去，够了就会返回库存,并更新销量
        Stock stock = checkStock(sid,num);
        int count = stockService.updateStockByOptimistic(stock,num);
        if (count == 0){
            throw new RuntimeException("并发更新库存失败，version不匹配") ;
        }
        return stock;
    }

    private int createOrder(Stock stock,int num) {
        StockOrder order = new StockOrder();
        order.setSid(stock.getId());
        order.setName(stock.getName());
        order.setNum(num);
        return orderMapper.insertSelective(order);
    }

    //检查售卖和数量，如果相等，说明库存不足
    private Stock checkStock(int sid,int num){
        if(num <= 0){
            throw new IllegalArgumentException("num must be positive");
        }
        Stock stock = stockService.getStockById(sid);
        if(stock == null){
            throw new IllegalArgumentException("商品不存在");
        }
        int expectSale = stock.getSale() +num;
        if(expectSale>stock.getCount()) {
            throw new RuntimeException("库存不足");
        }
        return stock;
    }

    private String buildJson(long reqId, int sid, int num, int userId) {
        return "{\"reqId\":" + reqId + ",\"sid\":" + sid + ",\"num\":" + num + ",\"userId\":" + userId + "}";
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
