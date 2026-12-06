package com.edgefromzero.architecture.fixtures.violating.forum.thread.application;

import com.edgefromzero.architecture.fixtures.violating.forum.thread.api.ThreadController;
import com.edgefromzero.architecture.fixtures.violating.identity.account.Account;

/** Planted violation: forum uses an identity class outside the facade, and application uses api. */
public class BadForumService {

    private final Account account = new Account();
    private final ThreadController controller = new ThreadController();

    public Object use() {
        return account.hashCode() + controller.hashCode();
    }
}
