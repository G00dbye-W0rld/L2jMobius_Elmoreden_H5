CREATE TABLE IF NOT EXISTS `merchant_licenses` (
  `id`               INT       AUTO_INCREMENT NOT NULL,
  `guild_id`         INT       NOT NULL,
  `npc_id`           INT       NOT NULL,
  `shop_key`         VARCHAR(64) NOT NULL,
  `zone_name`        VARCHAR(64) NOT NULL,
  `spawn_x`          INT       NOT NULL,
  `spawn_y`          INT       NOT NULL,
  `spawn_z`          INT       NOT NULL,
  `heading`          INT       NOT NULL DEFAULT 0,
  `margin_rate`      DOUBLE    NOT NULL DEFAULT 0.01,
  `expires_at`       BIGINT    NOT NULL,
  `adena_generated`  BIGINT    NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_shop` (`shop_key`),
  INDEX `idx_guild` (`guild_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;