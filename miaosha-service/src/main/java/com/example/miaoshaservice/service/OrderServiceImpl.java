package com.example.miaoshaservice.service;

import com.example.miaoshadao.dao.Stock;
import com.example.miaoshadao.dao.StockOrder;
import com.example.miaoshadao.dao.User;
import com.example.miaoshadao.mapper.StockOrderMapper;
import com.example.miaoshadao.tool.SnowflakeIdWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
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
import java.util.List;

@Service
public class OrderServiceImpl implements  OrderService{
    // 调度器
    private final ScheduledExecutorService scheduler =
            Executors.newSingleThreadScheduledExecutor();
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderServiceImpl.class);
    private final StockService stockService;
    private final StockOrderMapper orderMapper;
    private final UserService userService;
    private final SnowflakeIdWorker snowflakeIdWorker;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final RedisTemplate<Object, Object> redisTemplate;
    private final InventoryReservationService reservationService;

    public OrderServiceImpl(StockService stockService,
                            StockOrderMapper orderMapper,
                            UserService userService,
                            SnowflakeIdWorker snowflakeIdWorker,
                            KafkaTemplate<String, String> kafkaTemplate,
                            RedisTemplate<Object, Object> redisTemplate,
                            InventoryReservationService reservationService) {
        this.stockService = stockService;
        this.orderMapper = orderMapper;
        this.userService = userService;
        this.snowflakeIdWorker = snowflakeIdWorker;
        this.kafkaTemplate = kafkaTemplate;
        this.redisTemplate = redisTemplate;
        this.reservationService = reservationService;
    }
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

        long reqId = snowflakeIdWorker.nextId();
        String payload = buildJson(reqId, sid, num, userId);
        LOGGER.info("Redis开始原子预留库存, reqId={}", reqId);
        int res = reservationService.reserve(sid, num, reqId, payload);
        if (res == -2){
            throw new IllegalStateException("Redis 库存尚未初始化");
        }else if(res == -3){
            throw new IllegalStateException("库存正在调整，请稍后重试");
        }else if(res == -1) {
            throw new RuntimeException("商品售罄");
        }else if(res == 0){
            throw new RuntimeException("库存不足");
        }
        LOGGER.info("Redis库存与订单状态原子预留成功, reqId={}", reqId);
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
            if (!Integer.valueOf(userId).equals(cached.getUserId())) throw new RuntimeException("无权访问该订单");
            return cached;
        }

        StockOrder order = orderMapper.selectByPrimaryKey(reqId);
        if (order == null) {
            throw new RuntimeException("no order found");
        }
        if(!Integer.valueOf(userId).equals(order.getUserId())){
            throw new RuntimeException("无权访问该订单");
        }
        redisTemplate.opsForValue().set(orderKey, order, 10, TimeUnit.MINUTES);
        return order;
    }

    @Override
    public List<StockOrder> selectRecentOrders(int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return orderMapper.selectRecent(safeLimit);
    }

    // Kafka 发送失败时重试，最终失败由原子补偿脚本回补库存
    private void sendWithRetry(String payload, long reqId, int sid, int num,
                               AtomicInteger retry, int maxRetry) {
        ListenableFuture<SendResult<String, String>> future =
                kafkaTemplate.send("order_redis", String.valueOf(reqId), payload);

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
                        reservationService.fail(reqId, sid, num);
                    }
                }
        );

    }
    private Stock checkStockPessimistic(int sid,int num){
        if(num <= 0){
            throw new IllegalArgumentException("购买数量必须大于 0");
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
            throw new IllegalArgumentException("购买数量必须大于 0");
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

}
