package com.edgefromzero.architecture.fixtures.violating.common;

import com.edgefromzero.architecture.fixtures.violating.identity.facade.AccountView;

/** Planted violation: common depends on a module. */
public class BadCommon {

    public String use(AccountView view) {
        return view.handle();
    }
}
