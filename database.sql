CREATE DATABASE IF NOT EXISTS mymiaosha CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE mymiaosha;
SET NAMES utf8mb4;

-- ----------------------------
-- Table structure for stock
-- ----------------------------
DROP TABLE IF EXISTS `stock`;
CREATE TABLE `stock` (
                         `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
                         `name` varchar(50) NOT NULL DEFAULT '' COMMENT '名称',
                         `count` int(11) NOT NULL COMMENT '库存',
                         `sale` int(11) NOT NULL COMMENT '已售',
                         `version` int(11) NOT NULL COMMENT '乐观锁，版本号',
                         PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ----------------------------
-- Table structure for stock_order
-- ----------------------------
DROP TABLE IF EXISTS `stock_order`;
CREATE TABLE `stock_order` (
                               `id` bigint unsigned NOT NULL AUTO_INCREMENT,
                               `sid` int(11) NOT NULL COMMENT '库存ID',
                               `name` varchar(30) NOT NULL DEFAULT '' COMMENT '商品名称',
                               `user_id` int(11) DEFAULT NULL COMMENT '用户ID',
                               `num` int(11) NOT NULL DEFAULT 1 COMMENT '购买数量',
                               `create_time` timestamp NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
                               PRIMARY KEY (`id`),
                               KEY `idx_stock_order_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

DROP TABLE IF EXISTS `user`;
CREATE TABLE `user` (
                        `id` int(11) unsigned NOT NULL AUTO_INCREMENT,
                        `user_name` varchar(50) NOT NULL COMMENT '用户名',
                        PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO `stock` (`id`, `name`, `count`, `sale`, `version`)
VALUES (1, '演示商品', 100, 0, 0);

INSERT INTO `user` (`id`, `user_name`) VALUES
    (1, '演示用户'),
    (2, '并发用户02'), (3, '并发用户03'), (4, '并发用户04'), (5, '并发用户05'),
    (6, '并发用户06'), (7, '并发用户07'), (8, '并发用户08'), (9, '并发用户09'),
    (10, '并发用户10'), (11, '并发用户11'), (12, '并发用户12'), (13, '并发用户13'),
    (14, '并发用户14'), (15, '并发用户15'), (16, '并发用户16'), (17, '并发用户17'),
    (18, '并发用户18'), (19, '并发用户19'), (20, '并发用户20');
