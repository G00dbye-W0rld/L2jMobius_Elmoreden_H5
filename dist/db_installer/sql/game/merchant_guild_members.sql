CREATE TABLE IF NOT EXISTS `merchant_guild_members` (
  `player_obj_id`  INT      NOT NULL,
  `guild_id`       INT      NOT NULL,
  `rank`           TINYINT  NOT NULL DEFAULT 3,
  `joined_at`      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`player_obj_id`),
  INDEX `idx_guild` (`guild_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;