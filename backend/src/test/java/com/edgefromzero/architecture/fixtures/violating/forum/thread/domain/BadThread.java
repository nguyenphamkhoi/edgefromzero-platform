package com.edgefromzero.architecture.fixtures.violating.forum.thread.domain;

import com.edgefromzero.architecture.fixtures.violating.forum.thread.application.ThreadService;
import org.springframework.web.bind.annotation.RestController;

/** Planted violation: a domain class that uses Spring Web and the application layer. */
@RestController
public class BadThread {

    private final ThreadService service = new ThreadService();

    public Object service() {
        return service;
    }
}
