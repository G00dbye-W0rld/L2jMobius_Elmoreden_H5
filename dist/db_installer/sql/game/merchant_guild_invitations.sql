CREATE TABLE IF NOT EXISTS `merchant_guild_invitations` (
  `guild_id`       INT     NOT NULL,
  `player_obj_id`  INT     NOT NULL,
  `expires_at`     BIGINT  NOT NULL,
  PRIMARY KEY (`guild_id`, `player_obj_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;