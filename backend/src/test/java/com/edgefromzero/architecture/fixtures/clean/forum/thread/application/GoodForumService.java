package com.edgefromzero.architecture.fixtures.clean.forum.thread.application;

import com.edgefromzero.architecture.fixtures.clean.identity.facade.AccountView;

/** Fixture: a forum class that reads identity through its facade. */
public class GoodForumService {

    public String handleOf(AccountView view) {
        return view.handle();
    }
}
