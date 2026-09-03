# Miaosha 秒杀系统

一个基于 Spring Boot 的高并发秒杀演示项目。项目使用 Redis 原子预扣库存、Kafka 异步处理订单，并最终将库存和订单写入 MySQL，同时提供可以直接操作的 Web 演示页面。

## 项目功能

- 商品库存查询和库存调整
- Redis Lua 脚本原子预扣库存
- Kafka 异步下单和流量削峰
- MySQL 乐观锁扣减库存
- Snowflake 雪花算法生成订单号
- HMAC-SHA256 抢购凭证，凭证有效期为 60 秒
- 用户请求次数限制
- 订单状态查询和订单缓存
- Kafka 发送失败重试
- 异常订单库存回补
- Redis 与 MySQL 库存定时对账
- 响应式 Web 秒杀演示页面

## 并发与最终一致性

系统采用“Redis 库存预留 + Kafka 异步消息 + MySQL 事务落库 + 定时对账”的最终一致性方案：

1. Redis Lua 脚本在一次原子操作中完成库存扣减、订单状态、消息内容和待处理标记写入，避免只扣库存却丢失订单信息。
2. Kafka 使用订单号作为消息 Key，同一订单的重复消息会进入相同分区顺序处理。
3. MySQL 在一个事务中原子更新销量并插入订单，订单 ID 主键负责数据库幂等。
4. 只有数据库事务提交成功后，Redis 订单状态才会变成 `SUCCESS`。
5. 数据库库存不足时，Lua 补偿脚本只允许回补一次，避免重复消息造成库存增加多次。
6. 临时数据库异常不会立即回补，而是保留预留并等待 Kafka 或定时任务重试。
7. 应用异常退出后，待处理订单及消息内容仍保存在 Redis，超时任务会重新发送。
8. 没有在途订单时，定时对账会以 MySQL 为最终数据源修正 Redis 库存。
9. 库存预热、库存调整和定时对账共享维护锁，不会覆盖正在进行的库存预留。

在本地验证中，19 个用户同时下单均成功完成：MySQL 销量增加 19、Redis 库存减少 19、重复订单为 0、待处理订单最终归零。

## 使用的技术

| 类型 | 技术 |
| --- | --- |
| 后端 | Java、Spring Boot 2.6.13 |
| 数据访问 | MyBatis |
| 数据库 | MySQL 8.0 |
| 缓存 | Redis 7 |
| 消息队列 | Apache Kafka 3.9.1 |
| 构建工具 | Maven |
| 本地环境 | Docker Compose |
| 前端 | HTML、CSS、JavaScript |

## 项目目录

```text
miaosha/
├── miaosha-dao/       数据模型、MyBatis Mapper 和数据库访问
├── miaosha-service/   库存、用户、订单及消息消费业务
├── miaosha-web/       Spring Boot 启动入口、REST API 和演示页面
├── database.sql       数据库表结构及演示数据
├── docker-compose.yml MySQL、Redis、Kafka 本地环境
└── pom.xml            Maven 多模块父项目
```

应用只有一个启动入口：

```text
miaosha-web/src/main/java/com/example/miaoshaweb/MiaoshaWebApplication.java
```

## 运行前准备

电脑需要安装：

- Java 8 或更高版本
- Maven 3.8 或更高版本
- Docker Desktop

检查命令：

```bash
java -version
mvn -version
docker --version
```

## 快速启动

以下命令都在项目根目录 `miaosha` 中执行。

### 1. 启动 MySQL、Redis 和 Kafka

```bash
docker compose up -d
```

第一次执行会下载镜像并自动创建数据库、数据表和演示数据，可能需要等待一段时间。

查看容器状态：

```bash
docker compose ps
```

MySQL 显示 `healthy`，Redis 显示 `healthy`，Kafka 显示 `running` 后即可继续。

### 2. 构建项目

```bash
mvn clean package -DskipTests
```

构建成功后会生成：

```text
miaosha-web/target/miaosha-web-0.0.1-SNAPSHOT.jar
```

### 3. 启动应用

```bash
java -jar miaosha-web/target/miaosha-web-0.0.1-SNAPSHOT.jar
```

看到下面的日志说明启动成功：

```text
Started MiaoshaWebApplication
Tomcat started on port(s): 8080
```

### 4. 打开演示页面

浏览器访问：

<http://127.0.0.1:8080/>

演示页面可以：

- 查看总库存、已售数量和可售库存
- 增加或减少演示库存
- 设置购买数量并发起秒杀
- 自动查询订单处理结果
- 查看本次操作记录

默认演示数据：

| 数据 | 默认值 |
| --- | --- |
| 商品 ID | `1` |
| 商品名称 | `演示商品` |
| 初始库存 | `100` |
| 用户 ID | `1`（并发测试用户为 `2` 至 `20`） |
| 用户名称 | `演示用户` |

## 一键启动流程

已经下载过依赖后，可按顺序执行：

```bash
docker compose up -d
mvn clean package -DskipTests
java -jar miaosha-web/target/miaosha-web-0.0.1-SNAPSHOT.jar
```

## 接口说明

### 查询商品列表

```http
GET /api/stocks
```

### 查询单个商品

```http
GET /api/stocks/{sid}
```

### 调整库存

```http
POST /api/stocks/{sid}/inventory?count=10&operation=1
```

- `operation=1`：增加库存
- `operation=-1`：减少库存

### 获取抢购凭证

```http
POST /api/seckill/tokens?sid=1&userId=1
```

### 创建秒杀订单

```http
POST /api/seckill/orders
Content-Type: application/json
```

请求体：

```json
{
  "sid": 1,
  "num": 1,
  "userId": 1,
  "verifyHash": "上一步返回的凭证"
}
```

订单号以字符串形式返回，避免 JavaScript 处理大整数时丢失精度。

### 查询订单状态

```http
GET /api/seckill/orders/{requestId}?userId=1
```

可能的订单状态：

- `WAIT`：订单正在异步处理
- `SUCCESS`：订单创建成功
- `FAIL`：订单失败，Redis 库存已回补

### 查询全部用户的最近订单

```http
GET /api/seckill/orders/recent?limit=30
```

演示页面每 2 秒调用一次该接口，显示所有用户最近成功写入 MySQL 的订单。`limit` 可设置为 1～100。

## 服务端口和账号

| 服务 | 本机地址 | 说明 |
| --- | --- | --- |
| Web | `127.0.0.1:8080` | 演示页面和 REST API |
| MySQL | `127.0.0.1:13306` | 避免占用常见的 3306 端口 |
| Redis | `127.0.0.1:6379` | Redis 默认端口 |
| Kafka | `127.0.0.1:19092` | 避免占用常见的 9092 端口 |

本地 MySQL 默认配置：

```text
数据库：mymiaosha
用户名：root
密码：123456
```

以上账号仅用于本地演示，不应直接用于生产环境。

## 配置说明

主要配置文件：

```text
miaosha-service/src/main/resources/application.properties
```

可以通过环境变量覆盖默认配置：

| 环境变量 | 默认值 |
| --- | --- |
| `MYSQL_URL` | `jdbc:mysql://127.0.0.1:13306/mymiaosha...` |
| `MYSQL_USERNAME` | `root` |
| `MYSQL_PASSWORD` | `123456` |
| `REDIS_HOST` | `127.0.0.1` |
| `REDIS_PORT` | `6379` |
| `KAFKA_SERVERS` | `127.0.0.1:19092` |
| `SECKILL_HASH_SECRET` | 本地开发默认密钥 |

生产环境必须设置独立的 `SECKILL_HASH_SECRET`，并使用安全的数据库账号和密码。

## 运行测试

先确保 Docker 中的三个依赖服务正在运行，然后执行：

```bash
mvn test
```

## 停止项目

运行应用的终端中按：

```text
Control + C
```

停止 Docker 依赖服务：

```bash
docker compose down
```

该命令不会删除 MySQL 数据，下次启动仍会保留商品和订单。

如果需要删除容器和全部本地数据库数据：

```bash
docker compose down -v
```

注意：带 `-v` 的命令会永久删除该项目 Docker 数据卷中的 MySQL 数据。

## 常见问题

### 8080 端口被占用

启动时添加新的 Web 端口：

```bash
java -jar miaosha-web/target/miaosha-web-0.0.1-SNAPSHOT.jar --server.port=8081
```

然后访问 <http://127.0.0.1:8081/>。

### 页面显示服务连接失败

先检查依赖服务：

```bash
docker compose ps
```

如果服务未启动，执行：

```bash
docker compose up -d
```

### 修改了 database.sql 但数据库没有变化

初始化脚本只会在 MySQL 数据卷首次创建时执行。如需重新初始化演示数据库：

```bash
docker compose down -v
docker compose up -d
```

执行前请确认不需要保留现有订单数据。

### 用户提示请求次数超过限制

演示环境中，每个用户每小时最多尝试 10 次。可以等待限制过期，或重启并清理 Redis 容器：

```bash
docker compose restart redis
```
