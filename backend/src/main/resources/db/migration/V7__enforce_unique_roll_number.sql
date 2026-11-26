-- Enforce database-level uniqueness on roll_number
-- In MySQL and H2, UNIQUE constraints permit multiple NULL values
ALTER TABLE users ADD CONSTRAINT uk_user_roll_number UNIQUE (roll_number);
