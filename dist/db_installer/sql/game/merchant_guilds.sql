CREATE TABLE IF NOT EXISTS `merchant_guilds` (
  `id`                     INT           AUTO_INCREMENT NOT NULL,
  `name`                   VARCHAR(45)   NOT NULL,
  `consul_obj_id`          INT           NOT NULL,
  `adena_treasury`         BIGINT        NOT NULL DEFAULT 0,
  `level`                  TINYINT       NOT NULL DEFAULT 1,
  `total_adena_processed`  BIGINT        NOT NULL DEFAULT 0,
  `cycle_adena_processed`  BIGINT        NOT NULL DEFAULT 0,
  `cycle_license_ticks`    INT           NOT NULL DEFAULT 0,
  `cycle_tick_count`       INT           NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_name` (`name`),
  INDEX `idx_consul` (`consul_obj_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;