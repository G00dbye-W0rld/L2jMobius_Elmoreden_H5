CREATE TABLE IF NOT EXISTS `merchant_special_items` (
  `id`        INT     AUTO_INCREMENT NOT NULL,
  `guild_id`  INT     NOT NULL,
  `item_id`   INT     NOT NULL,
  `price`     BIGINT  NOT NULL DEFAULT 0,
  `count`     INT     NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  INDEX `idx_guild` (`guild_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;