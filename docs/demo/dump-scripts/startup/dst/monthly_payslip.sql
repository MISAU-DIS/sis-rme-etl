-- Destination of the out-of-the-box transformers demo.

CREATE TABLE IF NOT EXISTS `salary_scale` (
  `id` int(11) NOT NULL AUTO_INCREMENT,
  `min_value` double NOT NULL,
  `max_value` double NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `salary_scale_uk` (`min_value`, `max_value`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;

CREATE TABLE IF NOT EXISTS `monthly_payslip` (
  `pos` int(11) NOT NULL,
  `full_month` varchar(6) NOT NULL,
  `salary_month_start` date NOT NULL,
  `salary_month_end` date NOT NULL,
  `full_name` varchar(250) NOT NULL,
  `scale` varchar(30) NOT NULL,
  `base` double NOT NULL,
  `worked_days` int(11) NOT NULL,
  `salary` double NOT NULL,
  `salary_scale_id` int(11) NOT NULL,
  `uuid` char(38) NOT NULL,
  PRIMARY KEY (`pos`),
  UNIQUE KEY `monthly_payslip_uk` (`uuid`),
  CONSTRAINT `monthly_payslip_fk1` FOREIGN KEY (`salary_scale_id`) REFERENCES `salary_scale` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8;
