-- Source data shared by every ETL demo.
-- The script is idempotent: tables are created only when missing and rows are inserted only when
-- absent, so the existing data is preserved on each execution.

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

CREATE TABLE IF NOT EXISTS `system_table` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `table_name` varchar(100) NOT NULL,
  `unique_key_field` varchar(100) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `system_table_uk` (`table_name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `salary_parameter` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `scale` varchar(30) NOT NULL,
  `base` double NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `salary_parameter_uk` (`scale`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `employer` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `full_name` varchar(250) NOT NULL,
  `salary_scale_id` int(11) NOT NULL,
  PRIMARY KEY (`id`),
  CONSTRAINT `employer_fk1` FOREIGN KEY (`salary_scale_id`) REFERENCES `salary_parameter` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `employer_work_info` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `year` int(4) NOT NULL,
  `month` int(2) NOT NULL,
  `employer_id` int(11) NOT NULL,
  `worked_days` int(11) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `employer_work_info_uk` (`employer_id`, `year`, `month`),
  CONSTRAINT `employer_work_info_fk1` FOREIGN KEY (`employer_id`) REFERENCES `employer` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

INSERT IGNORE INTO office_type (id,type,uuid) VALUES
	 ('1','Main','b8adb61d-6a89-11ef-a189-e86a64ea1bc5'),
	 ('2','Anex','cabafdf3-6a89-11ef-a189-e86a64ea1bc5');

INSERT IGNORE INTO office (id,name, type_id, uuid) VALUES
	 ('10001','Main office',1,'9acc18fb-44ef-11ef-97f0-e86a64ea1bc5'),
	 ('10002','Anex 1',2,'9acc29ab-44ef-11ef-97f9-e76a64ea1bc5'),
	 ('10003','Anex 1',2,'9acc2be0-44ef-11ef-96f9-e86a64ea1bc5');

INSERT IGNORE INTO person (id,full_name, office_id, uuid) VALUES
	 ('100','Josh Muhamad',10001,'9acc18fb-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('101','Rasak Bustan',10002,'9acc29ab-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('102','Mary Cage',10001,'9acc2ab0-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('103','Urbanmo Bernado Kole',10003,'9acc2b04-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('104','Kumhalo Mbangalo',10003,'9acc2b62-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('105','Julios Pietre',10002,'9acc2ba4-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('106','Patricia Kumu',10001,'9acc2be0-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('107','Joao Almeida da Costa',10002,'9acc2c1e-44ef-11ef-97f9-e86a64ea1bc5'),
	 ('108','Rosimaria Augusto',10002,'9acc2c60-44ef-11ef-97f9-e86a64ea1bc5');

INSERT IGNORE INTO address (person_id,full_address,creation_date,uuid) VALUES
	 (100,'Josh Muhamad''s address','2024-07-18 14:20:41','4b6f44d2-4500-11ef-97f9-e86a64ea1bc5'),
	 (101,'Rasak Bustan''s address','2024-07-18 14:20:41','4b6f48aa-4500-11ef-97f9-e86a64ea1bc5'),
	 (102,'Mary Cage''s address','2024-07-18 14:20:41','4b6f4987-4500-11ef-97f9-e86a64ea1bc5'),
	 (103,'Urbanmo Bernado Kole''s address','2024-07-18 14:20:41','4b6f4a04-4500-11ef-97f9-e86a64ea1bc5'),
	 (104,'Kumhalo Mbangalo''s address','2024-07-18 14:20:41','4b6f4ad4-4500-11ef-97f9-e86a64ea1bc5'),
	 (105,'Julios Pietre''s address','2024-07-18 14:20:41','4b6f4b43-4500-11ef-97f9-e86a64ea1bc5'),
	 (106,'Patricia Kumu''s address','2024-07-18 14:20:41','4b6f4bb0-4500-11ef-97f9-e86a64ea1bc5'),
	 (107,'Joao Almeida da Costa''s address','2024-07-18 14:20:41','4b6f4c1c-4500-11ef-97f9-e86a64ea1bc5'),
	 (108,'Rosimaria Augusto''s address','2024-07-18 14:20:41','4b6f4c92-4500-11ef-97f9-e86a64ea1bc5');

INSERT IGNORE INTO system_table (table_name, unique_key_field) VALUES
	 ('office', 'uuid'),
	 ('person', 'uuid'),
	 ('address', 'uuid');

INSERT IGNORE INTO salary_parameter (id,scale,base) VALUES
	 ('1','SCLAE_I', 150),
	 ('2','SCLAE_II', 200),
	 ('3','SCLAE_III', 275);

INSERT IGNORE INTO employer (id, full_name, salary_scale_id) VALUES
	 (1, 'Risimey Khumalu',3),
	 (2, 'Barnabe Rustafar',2),
	 (3, 'Murth Jr',2),
	 (4, 'Matakule Julamo',3),
	 (5, 'Thomas Julai',1),
	 (6, 'Yumna Gugunhanhe',1),
	 (7, 'Lolocate Joane',2),
	 (8, 'Phumalang Juma',3),
	 (9, 'Lazaro Marmajo',1),
	 (10, 'Rasack Mane',1);

INSERT IGNORE INTO employer_work_info (year, month, employer_id, worked_days) VALUES
	 (2024, 8, 1, 30),
	 (2024, 8, 2, 28),
	 (2024, 8, 3, 30),
	 (2024, 8, 4, 27),
	 (2024, 8, 5, 27),
	 (2024, 8, 6, 29),
	 (2024, 8, 7, 30),
	 (2024, 8, 8, 26),
	 (2024, 8, 9, 30),
	 (2024, 8, 10, 29);

INSERT IGNORE INTO employer_work_info (year, month, employer_id, worked_days) VALUES
	 (2024, 7, 1, 31),
	 (2024, 7, 2, 29),
	 (2024, 7, 3, 30),
	 (2024, 7, 4, 31),
	 (2024, 7, 5, 25),
	 (2024, 7, 6, 31),
	 (2024, 7, 7, 28),
	 (2024, 7, 8, 31),
	 (2024, 7, 9, 30),
	 (2024, 7, 10, 27);
