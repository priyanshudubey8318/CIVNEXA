-- Add optional policy metadata columns to ai_knowledge_documents
ALTER TABLE ai_knowledge_documents ADD COLUMN version VARCHAR(50) NULL;
ALTER TABLE ai_knowledge_documents ADD COLUMN effective_date VARCHAR(50) NULL;
ALTER TABLE ai_knowledge_documents ADD COLUMN summary VARCHAR(500) NULL;
