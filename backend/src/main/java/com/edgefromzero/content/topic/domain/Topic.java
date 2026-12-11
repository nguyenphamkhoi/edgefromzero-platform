package com.edgefromzero.content.topic.domain;

import java.util.UUID;

/** A stored Topic: its address ({@code slug}) comes from the name it was first created with. */
public record Topic(UUID id, String slug, String name) {}
