-- Planted violation: a forum migration naming the identity schema.
CREATE TABLE forum.bad (account_id UUID REFERENCES identity.accounts (id));
