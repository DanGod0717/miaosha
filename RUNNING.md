# 本地运行

## 1. 启动依赖服务

在项目根目录执行：

```bash
docker compose up -d
```

首次启动会下载 MySQL、Redis 和 Kafka 镜像，并自动创建数据库与演示数据。
项目 Kafka 使用本机端口 `19092`，以避开常见的已有 Kafka `9092` 端口冲突。
项目 MySQL 使用本机端口 `13306`，以免影响电脑上已有的 MySQL 服务。

## 2. 构建三个模块

在项目根目录执行一次即可：

```bash
mvn clean package -DskipTests
```

## 3. 启动 Web 服务

```bash
java -jar miaosha-web/target/miaosha-web-0.0.1-SNAPSHOT.jar
```

浏览器访问 <http://localhost:8080/>。演示商品 ID 和用户 ID 都是 `1`。

停止依赖服务：

```bash
docker compose down
```

如需连同本地数据库数据一起清除，可使用 `docker compose down -v`。
