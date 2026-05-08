CREATE TABLE IF NOT EXISTS `companion_memory` (
  `id`              INT AUTO_INCREMENT NOT NULL,
  `owner_obj_id`    INT           NOT NULL,  -- playerObjId du propriétaire (stable entre restarts)
  `interlocutor_id` INT           NOT NULL,  -- playerObjId de l'interlocuteur
  `speaker`         VARCHAR(64)   NOT NULL,
  `message`         VARCHAR(512)  NOT NULL,
  `created_at`      TIMESTAMP     DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  INDEX `idx_pair` (`owner_obj_id`, `interlocutor_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
