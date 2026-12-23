CREATE TABLE ai_connections (
 provider varchar(20) PRIMARY KEY CHECK(provider IN ('OPENAI','XAI','GEMINI')),
 ciphertext text,
 enabled boolean NOT NULL DEFAULT false,
 revision uuid NOT NULL,
 updated_at timestamptz NOT NULL DEFAULT now(),
 CHECK (NOT enabled OR ciphertext IS NOT NULL)
);
