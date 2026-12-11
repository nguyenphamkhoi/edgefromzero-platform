-- Account deletion (IDN-13): the hourly job finds the accounts whose grace period is over.

CREATE INDEX users_deletion_due_idx ON identity.users (deletion_due_at) WHERE status = 'DELETION_SCHEDULED';
