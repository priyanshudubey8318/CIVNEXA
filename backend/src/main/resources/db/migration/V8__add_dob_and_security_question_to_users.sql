-- V8: Add Date of Birth and Security Question/Answer hash to users for OTP-free password recovery
ALTER TABLE users ADD COLUMN date_of_birth DATE NULL;
ALTER TABLE users ADD COLUMN security_question VARCHAR(255) NULL;
ALTER TABLE users ADD COLUMN security_answer_hash VARCHAR(255) NULL;
