CREATE TABLE IF NOT EXISTS `merchant_special_merchants` (
  `guild_id`   INT          NOT NULL,
  `spawn_x`    INT          NOT NULL,
  `spawn_y`    INT          NOT NULL,
  `spawn_z`    INT          NOT NULL,
  `heading`    INT          NOT NULL DEFAULT 0,
  `active`     TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (`guild_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;