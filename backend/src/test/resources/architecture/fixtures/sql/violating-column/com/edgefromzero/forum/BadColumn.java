package com.edgefromzero.forum;

// Planted violation: not compiled (test resource). A qualified column of another module's table.
class BadColumn {
    static final String C = "identity.users.email";
    static final String J = "SELECT u.id FROM identity.users u";
}
