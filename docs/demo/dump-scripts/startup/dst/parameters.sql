-- Destination of the power of parameters demo: a copy of office, person and address (with one
-- person less than the source) and the table that receives the verification results.

CREATE TABLE IF NOT EXISTS `office_type` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `type` varchar(10) NOT NULL,
  `creation_date` datetime DEFAULT CURRENT_TIMESTAMP,
  `uuid` char(38) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `office_type_uk` (`uuid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `office` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `name` varchar(250) NOT NULL,
  `type_id` int(11) NOT NULL,
  `creation_date` datetime DEFAULT CURRENT_TIMESTAMP,
  `uuid` char(38) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `office_uk` (`uuid`),
  CONSTRAINT `office_fk1` FOREIGN KEY (`type_id`) REFERENCES `office_type` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `person` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `full_name` varchar(250) NOT NULL,
  `creation_date` datetime DEFAULT CURRENT_TIMESTAMP,
  `office_id` int(11) NOT NULL,
  `uuid` char(38) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `person_uk` (`uuid`),
  CONSTRAINT `person_fk1` FOREIGN KEY (`office_id`) REFERENCES `office` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `address` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `person_id` int(11) NOT NULL,
  `full_address` varchar(500) NOT NULL,
  `creation_date` datetime DEFAULT CURRENT_TIMESTAMP,
  `uuid` char(38) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `address_uk` (`uuid`),
  CONSTRAINT `address_fk1` FOREIGN KEY (`person_id`) REFERENCES `person` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `table_info` (
  `id` int(11) NOT NULL,
  `table_name` varchar(100) NOT NULL,
  `unique_key_field` varchar(100) NOT NULL,
  `source_db` varchar(100) NOT NULL,
  `qty_records_on_src` int(11) NOT NULL,
  `qty_records_on_dst` int(11) NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

INSERT IGNORE INTO office_type (id,type,uuid) VALUES
	 ('1','Main','b8adb61d-6a89-11ef-a189-e86a64ea1bc5'),
	 ('2','Anex','cabafdf3-6a89-11ef-a189-e86a64ea1bc5');

INSERT IGNORE INTO office (id,name, type_id, uuid) VALUES
	 ('10001','Main office',1,'9acc18fb-44ef-11ef-97f0-e86a64ea1bc5'),
	 ('10002','Anex 1',2,'9acc29ab-44ef-11ef-97f9-e76a64ea1bc5'),
	 ('10003','Anex 1',2,'9acc2be0-44ef-11ef-96f9-e86a64ea1bc5');

INSERT IGNORE INTO person (id,full_name, office_id, uuid) VALUES
	 ('101','Rasak Bustan',10002,'9acc29ab-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('102','Mary Cage',10001,'9acc2ab0-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('103','Urbanmo Bernado Kole',10003,'9acc2b04-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('104','Kumhalo Mbangalo',10003,'9acc2b62-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('105','Julios Pietre',10002,'9acc2ba4-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('106','Patricia Kumu',10001,'9acc2be0-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('107','Joao Almeida da Costa',10002,'9acc2c1e-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('108','Rosimaria Augusto',10002,'9acc2c60-44ef-11ef-97f9-e86a64ea1bc5');

INSERT IGNORE INTO address (person_id,full_address,creation_date,uuid) VALUES
	 (101,'Rasak Bustan''s address','2024-07-18 14:20:41','4b6f48aa-4500-11ef-97f9-e86a64ea1bc5'),
	 (103,'Urbanmo Bernado Kole''s address','2024-07-18 14:20:41','4b6f4a04-4500-11ef-97f9-e86a64ea1bc5'),
	 (104,'Kumhalo Mbangalo''s address','2024-07-18 14:20:41','4b6f4ad4-4500-11ef-97f9-e86a64ea1bc5'),
	 (105,'Julios Pietre''s address','2024-07-18 14:20:41','4b6f4b43-4500-11ef-97f9-e86a64ea1bc5'),
	 (107,'Joao Almeida da Costa''s address','2024-07-18 14:20:41','4b6f4c1c-4500-11ef-97f9-e86a64ea1bc5'),
	 (108,'Rosimaria Augusto''s address','2024-07-18 14:20:41','4b6f4c92-4500-11ef-97f9-e86a64ea1bc5');
