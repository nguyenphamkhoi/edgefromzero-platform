package com.edgefromzero.architecture.fixtures.violating.identity.account;

import com.edgefromzero.architecture.fixtures.violating.app.AppThing;

/** Planted violation: a module depends on app. */
public class UsesApp {

    public Object use() {
        return new AppThing();
    }
}
