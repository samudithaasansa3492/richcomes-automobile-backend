-- H2 initialization script for garage schema
-- This script is executed when H2 starts to ensure the garage schema exists
CREATE SCHEMA IF NOT EXISTS garage;
CREATE SEQUENCE IF NOT EXISTS garage.service_job_number_seq START WITH 1;
