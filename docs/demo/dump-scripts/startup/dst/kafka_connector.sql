-- Destination of the Kafka connector demo: the people received from the topic etl_demo.person.

CREATE TABLE IF NOT EXISTS `person_message` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `person_id` int(11) NOT NULL,
  `full_name` varchar(250) NOT NULL,
  `creation_date` datetime DEFAULT NULL,
  `uuid` char(38) NOT NULL,
  `operation` varchar(10) DEFAULT NULL,
  `kafka_partition` int(11) DEFAULT NULL,
  `kafka_offset` bigint(20) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `person_message_uk` (`uuid`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;
