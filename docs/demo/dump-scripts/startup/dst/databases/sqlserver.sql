-- Destination of the SQL Server demo: same model as the source.
-- The commands are separated by GO.

CREATE TABLE office_type (
  id INT IDENTITY(1,1) NOT NULL,
  type NVARCHAR(10) NOT NULL,
  creation_date DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  uuid CHAR(38) NOT NULL,
  CONSTRAINT office_type_pk PRIMARY KEY (id),
  CONSTRAINT office_type_uk UNIQUE (uuid)
)
GO

CREATE TABLE office (
  id INT IDENTITY(1,1) NOT NULL,
  name NVARCHAR(250) NOT NULL,
  type_id INT NOT NULL,
  creation_date DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  uuid CHAR(38) NOT NULL,
  CONSTRAINT office_pk PRIMARY KEY (id),
  CONSTRAINT office_uk UNIQUE (uuid),
  CONSTRAINT office_fk1 FOREIGN KEY (type_id) REFERENCES office_type (id)
)
GO

CREATE TABLE person (
  id INT IDENTITY(1,1) NOT NULL,
  full_name NVARCHAR(250) NOT NULL,
  office_id INT NOT NULL,
  creation_date DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  uuid CHAR(38) NOT NULL,
  CONSTRAINT person_pk PRIMARY KEY (id),
  CONSTRAINT person_uk UNIQUE (uuid),
  CONSTRAINT person_fk1 FOREIGN KEY (office_id) REFERENCES office (id)
)
GO

CREATE TABLE address (
  id INT IDENTITY(1,1) NOT NULL,
  person_id INT NOT NULL,
  full_address NVARCHAR(500) NOT NULL,
  creation_date DATETIME2 DEFAULT CURRENT_TIMESTAMP,
  uuid CHAR(38) NOT NULL,
  CONSTRAINT address_pk PRIMARY KEY (id),
  CONSTRAINT address_uk UNIQUE (uuid),
  CONSTRAINT address_fk1 FOREIGN KEY (person_id) REFERENCES person (id)
)
GO
